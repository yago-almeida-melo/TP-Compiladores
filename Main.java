// Trabalho Prático 1 - Compiladores | Interpretador Bytecode
// 806454 - Yago Almeida Melo

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class Main {
    private static final int CAPACIDADE_PADRAO = 1024;
    private static final int BYTES_POR_LINHA = 4;

    public static void main(String[] args) {
        Opcoes opcoes;
        try {
            opcoes = new Opcoes(args);
        } catch (IllegalArgumentException erro) {
            System.err.println(erro.getMessage());
            mostrarAjuda(System.err);
            System.exit(2);
            return;
        }
        if (opcoes.ajuda) {
            mostrarAjuda(System.out);
            return;
        }

        Interpretador vm = new Interpretador(opcoes.otimizar);
        boolean carregouPrograma = false;
        int status = 0;
        try {
            BufferedReader entradaPadrao = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            Reader dados = entradaPadrao;
            if (opcoes.arquivo == null || opcoes.arquivo.equals("-")) {
                String dadosDoRead = vm.carregarPrograma(entradaPadrao, true);
                dados = new StringReader(dadosDoRead);
            } else {
                try (BufferedReader arquivo = Files.newBufferedReader(Paths.get(opcoes.arquivo), StandardCharsets.UTF_8)) {
                    vm.carregarPrograma(arquivo, false);
                }
            }

            carregouPrograma = true;
            vm.executar(dados, opcoes.capacidade);
        } catch (ErroBytecode erro) {
            vm.escrever("# error: " + erro.getMessage());
            status = 1;
        } catch (IOException erro) {
            vm.escrever("# error: cannot read input");
            status = 1;
        }
        if (opcoes.estatisticas && carregouPrograma) {
            System.err.println("instructions: " + vm.instrucoesExecutadas);
            System.err.println("optimized blocks: " + vm.blocosOtimizados);
        }
        if (status != 0) {
            System.exit(status);
        }
    }

    private static class Instrucao {
        final String nome;
        final String argumento;
        final int valor;
        Integer resultadoDoBloco;

        // Guarda o nome e o argumento da instrução e converte o valor de PUSH para int.
        Instrucao(String nome, String argumento) {
            this.nome = nome;
            this.argumento = argumento;
            this.valor = nome.equals("PUSH") ? lerInt(argumento, "invalid value") : 0;
        }
    }

    private static class Interpretador {
        static final List<String> COM_ARGUMENTO = Arrays.asList("PUSH", "STORE", "LOAD", "JMP", "JZ", "JNZ", "CALL", "LABEL");
        static final List<String> SEM_ARGUMENTO = Arrays.asList("NOP", "POP", "NEG", "HALT", "RET", "READ", "PRINT");
        static final List<String> BINARIAS = Arrays.asList("ADD", "SUB", "MUL", "DIV", "MOD", "EQ", "NEQ", "LT", "GT", "LE", "GE");
        final List<Instrucao> codigo = new ArrayList<>();
        final Map<String, Integer> rotulos = new HashMap<>();
        final Map<String, Integer> variaveis = new HashMap<>();
        final boolean otimizar;
        int[] pilha;
        int topo = -1;
        int pc;
        long instrucoesExecutadas;
        long blocosOtimizados;
        boolean jaImprimiu;

        // Define se o interpretador vai otimizar operações com constantes.
        Interpretador(boolean otimizar) {
            this.otimizar = otimizar;
        }

        // Carrega o bytecode e separa os dados de READ quando eles vêm na mesma entrada.
        String carregarPrograma(BufferedReader fonte, boolean dadosNaMesmaEntrada) throws IOException {
            String linha;
            while ((linha = fonte.readLine()) != null) {
                if (codigo.isEmpty() && linha.startsWith("\uFEFF")) {
                    linha = linha.substring(1);
                }
                String trecho = semComentario(linha);
                String texto = trecho.trim();
                if (dadosNaMesmaEntrada) {
                    if (texto.equals("---")) {
                        return lerDados(fonte, "");
                    }
                    if (linhaDeInteiros(texto)) {
                        return lerDados(fonte, trecho);
                    }
                }
                adicionarLinha(texto);
            }
            return "";
        }

        // Converte uma linha em instrução e registra o rótulo, se houver.
        void adicionarLinha(String linha) {
            int doisPontos = linha.indexOf(':');
            if (doisPontos >= 0) {
                registrarRotulo(linha.substring(0, doisPontos).trim());
                linha = linha.substring(doisPontos + 1).trim();
            }
            if (linha.isEmpty()) {
                // Linha vazia ocupa endereço no bytecode, por isso ela vira NOP.
                linha = "NOP";
            }
            String[] partes = linha.split("\\s+", 3);
            String nome = partes[0].toUpperCase();
            boolean binaria = BINARIAS.contains(nome);
            boolean temArgumento = COM_ARGUMENTO.contains(nome);
            if (!binaria && !temArgumento && !SEM_ARGUMENTO.contains(nome)) {
                throw new ErroBytecode("invalid instruction");
            }
            int palavras = temArgumento ? 2 : 1;
            if (partes.length != palavras) {
                throw new ErroBytecode("invalid instruction");
            }

            String argumento = temArgumento ? partes[1] : null;
            if (nome.equals("LABEL")) {
                registrarRotulo(argumento);
                nome = "NOP";
                argumento = null;
            } else if (otimizar && binaria) {
                dobrarUltimosPush(nome);
            }
            codigo.add(new Instrucao(nome, argumento));
        }

        // Pré-calcula a operação quando os dois operandos vêm de instruções PUSH consecutivas.
        void dobrarUltimosPush(String operacao) {
            int n = codigo.size();
            if (n < 2) {
                return;
            }
            Instrucao a = codigo.get(n - 2);
            Instrucao b = codigo.get(n - 1);
            if (!a.nome.equals("PUSH") || !b.nome.equals("PUSH")) {
                return;
            }
            if (b.valor == 0 && (operacao.equals("DIV") || operacao.equals("MOD"))) {
                // Divisão por zero
                return;
            }
            a.resultadoDoBloco = calcular(operacao, a.valor, b.valor);
        }

        // Valida o nome do rótulo e o associa à posição atual no código.
        void registrarRotulo(String nome) {
            if (nome.isEmpty()) {
                throw new ErroBytecode("invalid instruction");
            }
            for (int i = 0; i < nome.length(); i++) {
                char c = nome.charAt(i);
                boolean valido = (i == 0) ? (c == '_' || Character.isLetter(c)) : (c == '_' || Character.isLetterOrDigit(c));
                if (!valido) {
                    throw new ErroBytecode("invalid instruction");
                }
            }
            if (rotulos.containsKey(nome)) {
                throw new ErroBytecode("duplicate label");
            }
            rotulos.put(nome, codigo.size());
        }

        // Localiza a instrução de destino a partir de um rótulo ou endereço em bytes.
        int destino(String argumento) {
            Integer linha = rotulos.get(argumento);
            if (linha != null) {
                return linha;
            }
            if (inteiroDecimal(argumento)) {
                return indiceDoEndereco(lerInt(argumento, "invalid address"));
            }
            throw new ErroBytecode("undefined label");
        }

        // Valida o endereço em bytes e o converte em índice de linha.
        int indiceDoEndereco(int endereco) {
            int linha = endereco / BYTES_POR_LINHA;
            if (endereco < 0 || endereco % BYTES_POR_LINHA != 0 || linha > codigo.size()) {
                throw new ErroBytecode("invalid address");
            }
            return linha;
        }

        // Executa as instruções até encontrar HALT, chegar ao fim do código ou ocorrer um erro.
        void executar(Reader dados, int capacidade) {
            pilha = new int[capacidade];
            Scanner entrada = new Scanner(dados);
            while (pc < codigo.size()) {
                Instrucao atual = codigo.get(pc);
                pc++;
                if (atual.nome.equals("NOP")) {
                    continue;
                }
                instrucoesExecutadas++;
                switch (atual.nome) {
                    case "PUSH":
                        empilhar(atual.valor);
                        // O segundo PUSH também precisa caber, mesmo usando o resultado já calculado.
                        if (atual.resultadoDoBloco != null && topo + 1 < pilha.length) {
                            pilha[topo] = atual.resultadoDoBloco;
                            pc += 2;
                            blocosOtimizados++;
                        }
                        break;
                    case "POP":
                        desempilhar();
                        break;
                    case "NEG":
                        int valor = desempilhar();
                        empilhar(-valor);
                        break;
                    case "STORE":
                        variaveis.put(atual.argumento, desempilhar());
                        break;
                    case "LOAD":
                        Integer guardado = variaveis.get(atual.argumento);
                        if (guardado == null) {
                            throw new ErroBytecode("undefined variable");
                        }
                        empilhar(guardado);
                        break;
                    case "JMP":
                        pc = destino(atual.argumento);
                        break;
                    case "JZ":
                        if (desempilhar() == 0) {
                            pc = destino(atual.argumento);
                        }
                        break;
                    case "JNZ":
                        if (desempilhar() != 0) {
                            pc = destino(atual.argumento);
                        }
                        break;
                    case "CALL":
                        int inicioDaFuncao = destino(atual.argumento);
                        // O pc já aponta para a próxima linha. O RET precisa do endereço dela em bytes.
                        empilhar(pc * BYTES_POR_LINHA);
                        pc = inicioDaFuncao;
                        break;
                    case "RET":
                        pc = indiceDoEndereco(desempilhar());
                        break;
                    case "READ":
                        if (!entrada.hasNext()) {
                            throw new ErroBytecode("invalid input");
                        }
                        empilhar(lerInt(entrada.next(), "invalid input"));
                        break;
                    case "PRINT":
                        if (topo >= 0) {
                            escrever(Integer.toString(pilha[topo]));
                        }
                        break;
                    case "HALT":
                        return;
                    default:
                        int direito = desempilhar();
                        int esquerdo = desempilhar();
                        empilhar(calcular(atual.nome, esquerdo, direito));
                }
            }
        }

        // Acrescenta um valor ao topo da pilha ou sinaliza que ela está cheia.
        void empilhar(int valor) {
            if (topo + 1 == pilha.length) {
                throw new ErroBytecode("stack overflow");
            }
            pilha[++topo] = valor;
        }

        // Remove e devolve o valor do topo ou sinaliza que a pilha está vazia.
        int desempilhar() {
            if (topo < 0) {
                throw new ErroBytecode("stack underflow");
            }
            return pilha[topo--];
        }

        // Escreve na saída e separa os resultados por quebras de linha.
        void escrever(String texto) {
            if (jaImprimiu) {
                System.out.print('\n');
            }
            System.out.print(texto);
            System.out.flush();
            jaImprimiu = true;
        }
    }

    // Aplica uma operação aritmética ou uma comparação 
    private static int calcular(String operador, int a, int b) {
        switch (operador) {
            case "ADD":
                return a + b;
            case "SUB":
                return a - b;
            case "MUL":
                return a * b;
            case "DIV":
            case "MOD":
                if (b == 0) {
                    throw new ErroBytecode("div by zero");
                }
                return operador.equals("DIV") ? a / b : a % b;
            case "EQ":
                return a == b ? 1 : 0;
            case "NEQ":
                return a != b ? 1 : 0;
            case "LT":
                return a < b ? 1 : 0;
            case "GT":
                return a > b ? 1 : 0;
            case "LE":
                return a <= b ? 1 : 0;
            case "GE":
                return a >= b ? 1 : 0;
            default:
                throw new ErroBytecode("invalid instruction");
        }
    }

    // Converte o texto em inteiro de 32 bits ou lança o erro indicado.
    private static int lerInt(String texto, String erro) {
        try {
            return Integer.parseInt(texto);
        } catch (NumberFormatException e) {
            throw new ErroBytecode(erro);
        }
    }

    // Verifica se o texto contém apenas dígitos, com sinal opcional no início.
    private static boolean inteiroDecimal(String texto) {
        int inicio = texto.startsWith("+") || texto.startsWith("-") ? 1 : 0;
        if (inicio == texto.length()) {
            return false;
        }
        for (int i = inicio; i < texto.length(); i++) {
            char digito = texto.charAt(i);
            if (digito < '0' || digito > '9') {
                return false;
            }
        }
        return true;
    }

    // Verifica se todas as palavras da linha representam inteiros decimais.
    private static boolean linhaDeInteiros(String linha) {
        for (String palavra : linha.split("\\s+")) {
            if (!inteiroDecimal(palavra)) {
                return false;
            }
        }
        return true;
    }

    // Reúne os dados para READ e descarta os comentários das linhas restantes.
    private static String lerDados(BufferedReader fonte, String primeiraLinha) throws IOException {
        StringBuilder dados = new StringBuilder(primeiraLinha);
        String linha;
        while ((linha = fonte.readLine()) != null) {
            dados.append('\n').append(semComentario(linha));
        }
        return dados.toString();
    }

    // Retorna o trecho da linha que vem antes do primeiro #.
    private static String semComentario(String linha) {
        int comentario = linha.indexOf('#');
        return comentario < 0 ? linha : linha.substring(0, comentario);
    }

    private static class Opcoes {
        String arquivo;
        int capacidade = CAPACIDADE_PADRAO;
        boolean otimizar;
        boolean estatisticas;
        boolean ajuda;
        // Interpreta os argumentos da linha de comando e valida as opções de execução.
        Opcoes(String[] args) {
            for (int i = 0; i < args.length; i++) {
                String opcao = args[i];
                switch (opcao) {
                    case "-h":
                    case "--help":
                        ajuda = true;
                        break;
                    case "--optimize":
                        otimizar = true;
                        break;
                    case "--stats":
                        estatisticas = true;
                        break;
                    case "--stack-size":
                        i++;
                        if (i == args.length) {
                            throw new IllegalArgumentException("Informe a capacidade da pilha.");
                        }
                        try {
                            capacidade = Integer.parseInt(args[i]);
                        } catch (NumberFormatException erro) {
                            capacidade = 0;
                        }
                        if (capacidade <= 0) {
                            throw new IllegalArgumentException("A capacidade da pilha deve ser um inteiro positivo.");
                        }
                        break;
                    default:
                        if (arquivo != null || (opcao.startsWith("-") && !opcao.equals("-"))) {
                            throw new IllegalArgumentException("Argumento invalido: " + opcao);
                        }
                        arquivo = opcao;
                }
            }
        }
    }

    // Como executar com os argumentos
    private static void mostrarAjuda(PrintStream destino) {
        destino.println("Uso: java -cp build Main [opcoes] [arquivo|-]");
        destino.println("=================== ARGS ===================");
        destino.println("  -h, --help       Exibe esta ajuda.");
        destino.println("  --optimize       Otimiza o bytecode antes de executar.");
        destino.println("  --stats          Exibe estatisticas da execucao.");
        destino.println("  --stack-size N   Define a capacidade da pilha (inteiro positivo, padrao 1024).");
        destino.println("  arquivo          Le o bytecode do arquivo e os dados de READ da entrada padrao.");
        destino.println("  -                Le o bytecode da entrada padrao, assim como omitir o arquivo.");
        destino.println("Se o bytecode vier da entrada padrao, separe os dados de READ com ---.");
    }

    private static class ErroBytecode extends RuntimeException {
        private static final long serialVersionUID = 1L;
        // Cria uma exceção com a mensagem de erro do interpretador.
        ErroBytecode(String mensagem) {
            super(mensagem);
        }
    }
}
