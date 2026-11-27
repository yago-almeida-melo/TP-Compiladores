import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Main {
    private boolean primeiraLinha = true;

    public static void main(String[] args) throws IOException {
        new Main().executar();
    }

    private void executar() throws IOException {
        try (BufferedReader leitor = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            Entrada entrada = new Entrada(leitor);
            Instrucao[] programa = Montador.montar(entrada.lerCodigo());
            Otimizador.otimizar(programa);
            new MaquinaVirtual().executar(programa, entrada, this::imprimir);
        } catch (IllegalArgumentException erro) {
            imprimir("# error: " + erro.getMessage());
        }
    }

    private void imprimir(String linha) {
        if (!primeiraLinha) {
            System.out.print('\n'); // A quebra de linha fica entre os resultados.
        }
        System.out.print(linha);
        primeiraLinha = false;
    }
}

final class Entrada {
    private static final Pattern LINHA_DE_DADOS = Pattern.compile("[+-]?[0-9]+(?:\\s.*)?");
    private final BufferedReader leitor;
    private StringTokenizer dados = new StringTokenizer("");

    Entrada(BufferedReader leitor) {
        this.leitor = leitor;
    }

    List<String> lerCodigo() throws IOException {
        List<String> linhas = new ArrayList<>();
        String linha;
        while ((linha = leitor.readLine()) != null) {
            if (linhas.isEmpty() && linha.startsWith("\uFEFF")) {
                linha = linha.substring(1);
            }
            linha = limpar(linha);
            if (LINHA_DE_DADOS.matcher(linha).matches()) {
                dados = new StringTokenizer(linha); // O primeiro READ começa aqui.
                break;
            }
            // Linhas vazias também contam nos endereços de salto.
            linhas.add(linha);
        }
        return linhas;
    }

    int lerInteiro() throws IOException {
        while (!dados.hasMoreTokens()) {
            String linha = leitor.readLine();
            if (linha == null) {
                throw new IllegalArgumentException("missing input");
            }
            dados = new StringTokenizer(limpar(linha));
        }
        return Instrucao.inteiro(dados.nextToken());
    }

    private static String limpar(String linha) {
        int comentario = linha.indexOf('#');
        return (comentario < 0 ? linha : linha.substring(0, comentario)).strip();
    }
}

enum Operacao {
    PUSH, POP, ADD, SUB, MUL, DIV, MOD, NEG,
    STORE, LOAD,
    JMP, JZ, JNZ, HALT,
    EQ, NEQ, LT, GT, LE, GE,
    CALL, RET, PRINT, READ, NOP
}

final class Instrucao {
    static final int BYTES = Integer.BYTES;
    static final Instrucao VAZIA = new Instrucao(Operacao.NOP, 0, null);

    final Operacao op;
    // Guarda o valor de PUSH ou o índice para onde o salto leva.
    final int argumento;
    final String variavel;

    Instrucao(Operacao op, int argumento, String variavel) {
        this.op = op;
        this.argumento = argumento;
        this.variavel = variavel;
    }

    static int inteiro(String texto) {
        try {
            return Integer.parseInt(texto);
        } catch (NumberFormatException erro) {
            throw new IllegalArgumentException("invalid integer " + texto);
        }
    }

    static int indiceDoEndereco(int endereco, int tamanho) {
        int indice = endereco / BYTES;
        if (endereco < 0 || endereco % BYTES != 0 || indice > tamanho) {
            throw new IllegalArgumentException("invalid address " + endereco);
        }
        return indice; // O índice igual ao tamanho marca o fim do programa.
    }
}

final class Montador {
    private static final Pattern ROTULO = Pattern.compile("([^\\s:]+)\\s*:\\s*(.*)");
    private static final Pattern NUMERO = Pattern.compile("[+-]?[0-9]+");

    private Montador() {}

    static Instrucao[] montar(List<String> linhas) {
        Map<String, Integer> rotulos = new HashMap<>();
        // Um salto pode usar um rótulo que só aparece mais adiante.
        for (int i = 0; i < linhas.size(); i++) {
            String linha = linhas.get(i);
            Matcher prefixo = ROTULO.matcher(linha);
            if (prefixo.matches()) {
                registrar(rotulos, prefixo.group(1), i);
                linha = prefixo.group(2); // Em "fim: HALT", ainda precisamos montar o HALT.
            }
            String[] partes = linha.split("\\s+");
            if (partes[0].equalsIgnoreCase("LABEL")) {
                conferirOperandos(partes, 1, i);
                registrar(rotulos, partes[1], i);
                linha = "";
            }
            linhas.set(i, linha);
        }

        Instrucao[] programa = new Instrucao[linhas.size()];
        for (int i = 0; i < programa.length; i++) {
            programa[i] = decodificar(linhas.get(i), rotulos, i, programa.length);
        }
        return programa;
    }

    private static Instrucao decodificar(String linha, Map<String, Integer> rotulos,
                                         int indice, int tamanho) {
        if (linha.isEmpty()) {
            return Instrucao.VAZIA;
        }
        String[] partes = linha.split("\\s+");
        Operacao op;
        try {
            op = Operacao.valueOf(partes[0].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException erro) {
            throw new IllegalArgumentException("unknown opcode " + partes[0] + " at line " + (indice + 1));
        }
        int operandos = switch (op) {
            case PUSH, STORE, LOAD, JMP, JZ, JNZ, CALL -> 1;
            default -> 0;
        };
        conferirOperandos(partes, operandos, indice);
        return switch (op) {
            case PUSH -> new Instrucao(op, Instrucao.inteiro(partes[1]), null);
            case STORE, LOAD -> new Instrucao(op, 0, partes[1]);
            case JMP, JZ, JNZ, CALL -> new Instrucao(op, destino(partes[1], rotulos, tamanho), null);
            default -> new Instrucao(op, 0, null);
        };
    }

    private static void registrar(Map<String, Integer> rotulos, String nome, int indice) {
        if (NUMERO.matcher(nome).matches()) {
            throw new IllegalArgumentException("invalid label " + nome);
        }
        if (rotulos.putIfAbsent(nome, indice) != null) {
            throw new IllegalArgumentException("duplicate label " + nome);
        }
    }

    private static int destino(String texto, Map<String, Integer> rotulos, int tamanho) {
        if (NUMERO.matcher(texto).matches()) {
            return Instrucao.indiceDoEndereco(Instrucao.inteiro(texto), tamanho);
        }
        Integer indice = rotulos.get(texto);
        if (indice == null) {
            throw new IllegalArgumentException("unknown label " + texto);
        }
        return indice;
    }

    private static void conferirOperandos(String[] partes, int quantidade, int indice) {
        if (partes.length != quantidade + 1) {
            throw new IllegalArgumentException("wrong operand count for " + partes[0]
                    + " at line " + (indice + 1));
        }
    }
}

final class Otimizador {
    private Otimizador() {}

    static void otimizar(Instrucao[] programa) {
        // Primeiro calculamos os destinos a partir dos saltos originais.
        // De trás para frente, cada NOP aproveita o destino da linha seguinte.
        int[] destinos = new int[programa.length + 1];
        destinos[programa.length] = programa.length;
        for (int i = programa.length - 1; i >= 0; i--) {
            Instrucao instrucao = programa[i];
            switch (instrucao.op) {
                case NOP:
                    destinos[i] = destinos[i + 1];
                    break;
                case JMP:
                    destinos[i] = instrucao.argumento;
                    break;
                default:
                    destinos[i] = i;
            }
        }

        for (int i = 0; i < programa.length; i++) {
            Instrucao instrucao = programa[i];
            switch (instrucao.op) {
                case JMP:
                case JZ:
                case JNZ:
                case CALL:
                    int destino = destinos[instrucao.argumento];
                    if (destino != instrucao.argumento) {
                        programa[i] = new Instrucao(instrucao.op, destino, instrucao.variavel);
                    }
                    break;
                default:
                    break;
            }
        }
    }
}

final class MaquinaVirtual {
    private static final int CAPACIDADE_PILHA = 65_536;
    private final int[] pilha = new int[CAPACIDADE_PILHA];
    private final Map<String, Integer> memoria = new HashMap<>();
    private int altura; // Também é o índice da próxima posição livre.

    void executar(Instrucao[] programa, Entrada entrada, Consumer<String> saida) throws IOException {
        int pc = 0;
        while (pc < programa.length) {
            Instrucao instrucao = programa[pc++]; // Agora pc aponta para a próxima instrução.
            switch (instrucao.op) {
                case NOP -> {}
                case HALT -> { return; }
                case PUSH -> empilhar(instrucao.argumento);
                case POP -> desempilhar();
                case ADD, SUB, MUL, DIV, MOD, EQ, NEQ, LT, GT, LE, GE -> operar(instrucao.op);
                case NEG -> {
                    exigir(1);
                    pilha[altura - 1] = -pilha[altura - 1];
                }
                case STORE -> memoria.put(instrucao.variavel, desempilhar());
                case LOAD -> {
                    Integer valor = memoria.get(instrucao.variavel);
                    if (valor == null) {
                        throw new IllegalArgumentException("undefined variable " + instrucao.variavel);
                    }
                    empilhar(valor);
                }
                case JMP -> pc = instrucao.argumento;
                case JZ -> { // JZ e JNZ consomem a condição mesmo quando seguem em frente.
                    if (desempilhar() == 0) {
                        pc = instrucao.argumento;
                    }
                }
                case JNZ -> {
                    if (desempilhar() != 0) {
                        pc = instrucao.argumento;
                    }
                }
                case CALL -> {
                    // RET vai buscar esse endereço em bytes na mesma pilha dos dados.
                    empilhar(pc * Instrucao.BYTES);
                    pc = instrucao.argumento;
                }
                case RET -> pc = Instrucao.indiceDoEndereco(desempilhar(), programa.length);
                case READ -> empilhar(entrada.lerInteiro());
                case PRINT -> {
                    if (altura > 0) {
                        saida.accept(Integer.toString(pilha[altura - 1]));
                    }
                }
            }
        }
    }

    private void operar(Operacao op) {
        exigir(2);
        int a = pilha[altura - 2];
        int b = pilha[altura - 1]; // Em SUB e DIV, o topo é o operando da direita.
        if ((op == Operacao.DIV || op == Operacao.MOD) && b == 0) {
            throw new IllegalArgumentException("div by zero");
        }
        pilha[altura - 2] = switch (op) {
            case ADD -> a + b;
            case SUB -> a - b;
            case MUL -> a * b;
            case DIV -> a / b;
            case MOD -> a % b;
            case EQ -> a == b ? 1 : 0;
            case NEQ -> a != b ? 1 : 0;
            case LT -> a < b ? 1 : 0;
            case GT -> a > b ? 1 : 0;
            case LE -> a <= b ? 1 : 0;
            case GE -> a >= b ? 1 : 0;
            default -> throw new AssertionError(op);
        };
        altura--;
    }

    private void exigir(int quantidade) {
        if (altura < quantidade) {
            throw new IllegalArgumentException("stack underflow");
        }
    }

    private int desempilhar() {
        exigir(1);
        return pilha[--altura];
    }

    private void empilhar(int valor) {
        if (altura == pilha.length) {
            throw new IllegalArgumentException("stack overflow");
        }
        pilha[altura++] = valor;
    }
}
