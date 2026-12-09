# Guia de estudo do interpretador bytecode para a entrevista

Este guia acompanha o caminho de uma instrução desde a leitura da linha até a mudança na pilha. Para estudar, tente prever o valor de `pc`, desenhar a pilha e explicar qual instrução será executada em seguida. O código do interpretador e o executor de testes estão no repositório. [Main.java](Main.java) · [InterpreterTest.java](tests/InterpreterTest.java)

Nos exemplos, `[3, 5]` representa uma pilha com `3` no fundo e `5` no topo. Os índices de `codigo` começam em zero. Para transformar um índice em endereço de bytecode, multiplique por quatro.

## Roteiro de leitura

1. [Entenda o que a máquina executa](#1-o-que-este-programa-executa).
2. [Acompanhe a entrada até a execução](#4-do-terminal-até-a-execução).
3. [Relacione linhas, índices e endereços](#10-linhas-índices-e-endereços).
4. [Siga os exemplos no papel](#15-exemplos-completos-passo-a-passo).
5. [Compare a execução com e sem otimização](#16-a-otimização-de-constantes).
6. [Confira como os testes funcionam](#20-como-os-testes-funcionam).
7. [Resolva os exercícios e compare com o gabarito](#23-exercícios-para-resolver-no-papel).

## 1. O que este programa executa

A entrada da máquina virtual já contém instruções de pilha. A expressão `3 + 5`, por exemplo, pode chegar assim ao interpretador.

```text
PUSH 3
PUSH 5
ADD
PRINT
```

Depois dos dois `PUSH`, a pilha contém `[3, 5]`. `ADD` tira primeiro o `5`, depois o `3`, e empilha `8`. `PRINT` escreve esse `8` e o conserva no topo. Ao chegar ao fim da lista de instruções, a execução termina.

| Nível | O que acontece |
| --- | --- |
| Implementação Java | `javac` compila `Main.java` em arquivos `.class`. A JVM executa essas classes. |
| Linguagem do trabalho | O interpretador lê o bytecode textual, reconhece cada instrução e simula seus efeitos. |

## 2. Estrutura do arquivo e fluxo de execução

O projeto requer JDK 8 ou superior. O interpretador fica em um arquivo Java, com as classes auxiliares dentro de `Main`. No PowerShell, rode os comandos abaixo na pasta que contém `Main.java`. O script cria `build` e compila o interpretador e a suíte.

```powershell
.\compilar.cmd
java -cp build Main examples/functions.bc
```

O exemplo imprime `10`. A opção `-cp build` informa ao Java onde encontrar as classes compiladas. [Script de compilação](compilar.cmd) · [Exemplo de função](examples/functions.bc)

| Parte de `Main.java` | O que procurar |
| --- | --- |
| `main` e `Opcoes` | Escolha da entrada, configuração da pilha, ajuda e código de saída. |
| `Instrucao` | Os dados de uma linha já reconhecida, como o nome `PUSH` e o inteiro a empilhar. |
| `Interpretador` | A lista `codigo`, os mapas de rótulos e variáveis, a pilha e o contador `pc`. |
| `Interpretador.carregarPrograma` e `adicionarLinha` | Leitura do texto e inclusão de uma instrução por linha de código. |
| `Interpretador.executar` | O laço que busca a próxima instrução e o `switch` que aplica seu efeito. |
| `dobrarUltimosPush` e `calcular` | O cálculo antecipado das constantes e a aritmética compartilhada com a execução normal. |
| `ErroBytecode` e `Interpretador.escrever` | Como uma falha chega a `main` e como valores e mensagens aparecem no terminal. |

```mermaid
flowchart TD
    A["main lê as opções"] --> B["carregarPrograma lê o bytecode"]
    B --> C["adicionarLinha registra rótulos e monta codigo"]
    C --> D["executar inicia a pilha e busca a instrução em pc"]
    D --> E["A instrução altera a pilha, as variáveis, a saída ou pc"]
    E -->|próxima instrução| D
    D -->|HALT ou fim do código| F["main encerra e, com --stats, mostra os contadores"]
```

A otimização acontece enquanto `adicionarLinha` monta `codigo`. Com `--optimize`, ao encontrar uma operação binária, o método verifica se as duas instruções anteriores permitem calcular o resultado naquele momento.

## 3. Elementos de Java usados na implementação

Os tipos usados vêm da biblioteca padrão do Java.

| Tipo ou recurso | Uso no interpretador |
| --- | --- |
| `BufferedReader` e `InputStreamReader` | Ler `System.in` em UTF-8 e obter uma linha por chamada a `readLine()`. |
| `Files.newBufferedReader` e `Paths.get` | Abrir o arquivo de bytecode indicado no terminal. |
| `Reader`, `StringReader` e `Scanner` | Fornecer os dados de `READ` e separar seus valores em palavras. |
| `List`, `ArrayList` e `Arrays.asList` | Guardar as instruções em ordem e agrupar os nomes das operações aceitas. |
| `Map` e `HashMap` | Associar um rótulo a um índice ou uma variável ao inteiro que ela guarda. |
| `PrintStream` | Permitir que `mostrarAjuda` escreva em `System.out` ou em `System.err`. |

As classes aninhadas são `private static class`. Cada objeto `Interpretador` criado por `main` possui seu próprio estado. Em `final List<Instrucao> codigo`, a palavra `final` mantém a referência à mesma lista enquanto `adicionarLinha` acrescenta elementos.

`int` armazena um inteiro de 32 bits. `Integer` também admite `null`. É por isso que `resultadoDoBloco` pode representar tanto um bloco sem resultado pré-calculado (`null`) quanto um bloco cujo resultado é zero.

| Constante | Significado |
| --- | --- |
| `CAPACIDADE_PADRAO = 1024` | Número de inteiros que cabem na pilha por padrão. Endereços de retorno também ocupam vagas. |
| `BYTES_POR_LINHA = 4` | Distância entre duas linhas consecutivas no endereçamento do bytecode. Assim, a quarta linha tem endereço `12`. |

## 4. Do terminal até a execução

`main(String[] args)` coordena o programa. Primeiro cria `Opcoes` a partir de `args`. Com `--help` ou `-h`, chama `mostrarAjuda(System.out)` e termina. Com argumentos inválidos, escreve a mensagem e a ajuda em `System.err` e encerra com status `2`.

Depois de validar as opções, `main` cria um `Interpretador` e escolhe de onde virão o código e os dados.

| Comando | Fonte do bytecode | Fonte dos valores de `READ` |
| --- | --- | --- |
| `java -cp build Main` ou `java -cp build Main -` | Entrada padrão até o separador, a primeira linha de inteiros ou EOF. | O restante da mesma entrada, guardado em texto e lido por um `StringReader`. |
| `java -cp build Main examples/read.bc` | Todas as linhas do arquivo UTF-8. | Entrada padrão. Os inteiros podem ser digitados durante a execução. |

No modo arquivo, o `try` que abre o `BufferedReader` também fecha o arquivo após a leitura. Quando o carregamento termina, `main` marca `carregouPrograma = true` e chama `vm.executar(dados, opcoes.capacidade)`.

| Status do processo | Quando ocorre | Saída relacionada |
| --- | --- | --- |
| `0` | O programa termina normalmente ou exibe a ajuda. | `PRINT` e ajuda vão para `stdout`. |
| `1` | Erro de bytecode ou de leitura. | `stdout` recebe uma mensagem com o prefixo `# error:`. |
| `2` | Uso inválido da linha de comando. | Mensagem e ajuda em `stderr`. |

Com `--stats`, `main` escreve os contadores em `stderr` quando o carregamento já terminou, inclusive se uma instrução falhar durante a execução. Um erro de sintaxe encontrado ao carregar o programa encerra o processo antes dessa contagem.

## 5. Opcoes e os argumentos do terminal

Em `java -cp build Main --optimize --stack-size 64 examples/functions.bc`, a JVM consome `-cp build`. O construtor `Opcoes(String[] args)` recebe e percorre os argumentos que aparecem depois de `Main`.

| Argumento | Campo e efeito |
| --- | --- |
| `--optimize` | `otimizar` ativa o cálculo antecipado de operações sobre constantes. |
| `--stats` | `estatisticas` solicita a contagem de instruções executadas e blocos otimizados. |
| `--stack-size N` | `capacidade` recebe o inteiro positivo seguinte. Um valor ausente, fora do intervalo de `int`, zero ou negativo produz erro de uso. |
| `-h` ou `--help` | `ajuda` solicita as instruções de uso. |
| Caminho do arquivo ou `-` | `arquivo` seleciona a fonte do código. O programa aceita um único caminho. |

## 6. Como carregarPrograma separa código e dados

`carregarPrograma` lê cada linha, chama `semComentario` para retirar o trecho a partir de `#` e usa `trim()` para retirar espaços das pontas. Se ainda estiver na parte de código, entrega o texto a `adicionarLinha`. A instrução entra na lista nessa mesma leitura.

Quando código e dados vêm de `System.in`, uma linha com `---` marca o início dos dados. No exemplo abaixo, o comentário após `-3` é retirado e o segundo `READ` lê `+5`. `SUB` calcula `-3 - 5` e a saída é `-8`.

```text
READ
READ
SUB
PRINT
HALT
---
-3 # primeiro valor
+5
```

Outra forma aceita é começar os dados com uma linha como `-3 +5`. `linhaDeInteiros` separa a linha em palavras e chama `inteiroDecimal` para cada uma. A regra aceita um sinal opcional e exige pelo menos um dígito de `0` a `9`. Quando encontra essa linha, o carregador a inclui como **primeira linha de dados**. O separador `---`, por sua vez, é descartado. `lerDados` junta o restante até EOF.

A identificação do início dos dados só verifica a grafia dos números. Por exemplo, `2147483648` tem grafia decimal, mas `READ` produz `# error: invalid input` se tentar convertê-lo para `int`. Ao digitar código e dados no terminal, é preciso terminar o fluxo com EOF para que a execução comece. No Windows, pode-se usar `Ctrl+Z` e `Enter`.

`HALT` tem efeito dentro de `executar`. O carregamento segue pelo código depois de `HALT`, permitindo que uma função definida mais adiante seja encontrada por um `CALL` anterior. Linhas de código vazias e linhas só de comentário viram `NOP` e conservam seu endereço.

**Formato do arquivo de teste.** O leitor aceita finais de linha LF e CRLF. Salve o bytecode em UTF-8 sem BOM. Na implementação atual, a marca inicial `U+FEFF` chega ao parser e pode tornar inválida a primeira instrução. A suíte tem um caso específico para essa situação.

## 7. Instrucao e as listas de operações

Cada instrução reconhecida contém quatro campos.

| Campo | Exemplo de conteúdo |
| --- | --- |
| `nome` | `"PUSH"` ou `"ADD"`, usado pelo `switch` em `executar`. |
| `argumento` | `"10"` em `PUSH 10` ou `"x"` em `STORE x`. Vale `null` para `ADD`. |
| `valor` | `10` em `PUSH 10`, convertido no construtor. Vale zero para as outras instruções. |
| `resultadoDoBloco` | Resultado opcional associado ao primeiro `PUSH` de uma sequência otimizada. Começa em `null`. |

As três listas de `Interpretador` ajudam a ler a sintaxe.

- `COM_ARGUMENTO` contém os nomes que exigem uma palavra a mais na linha, como `PUSH 10`, `LOAD x` e `JMP fim`. `LABEL` também entra aqui para exigir um nome de rótulo.
- `SEM_ARGUMENTO` reúne `NOP`, `POP`, `NEG`, `HALT`, `RET`, `READ` e `PRINT`.
- `BINARIAS` reúne as operações aritméticas e comparações que retiram dois valores da pilha. `ADD` é escrito sozinho porque seus dois operandos já estão na pilha.

## 8. Como adicionarLinha reconhece uma instrução

Considere a linha `inicio: PUSH 10 # valor inicial`.

1. `carregarPrograma` já entregou o trecho `inicio: PUSH 10`. `adicionarLinha` encontra `:` e registra `inicio` com o índice atual de `codigo`.
2. O restante, `PUSH 10`, é dividido por `split("\\s+", 3)`. Espaços e tabulações separam as palavras. A terceira parte, se existir, já indica argumento em excesso.
3. `toUpperCase()` converte a primeira palavra. O nome `PUSH` aparece em `COM_ARGUMENTO`, portanto o método exige exatamente duas palavras.
4. O construtor de `Instrucao` converte `"10"` para o inteiro `10`. A instrução entra na lista com esse valor pronto para uso, inclusive se for visitada várias vezes em um laço.

Com `inicio:` sozinho, a linha restante está vazia e vira `NOP`. A forma `LABEL inicio` também registra o rótulo e ocupa uma posição com `NOP`. Com uma operação binária e `--optimize`, `adicionarLinha` chama `dobrarUltimosPush` antes de inserir a nova instrução.

Os nomes das variáveis e dos rótulos mantêm a grafia original. Por exemplo, `x` e `X` podem guardar valores distintos. Para as instruções, `toUpperCase()` usa o idioma padrão da JVM. Escrever `DIV` e `PRINT` como aparecem nas listas evita que a conversão do `i` minúsculo dependa desse idioma.

| Linha | O que acontece durante o carregamento |
| --- | --- |
| `PUSH` ou `ADD 2` | `# error: invalid instruction` porque a quantidade de palavras está errada. |
| `BOGUS` | `# error: invalid instruction` porque a operação é desconhecida. |
| `PUSH abc` ou `PUSH 2147483648` | `# error: invalid value` porque o argumento de `PUSH` precisa caber em `int`. |

Um `BOGUS` depois de `HALT` ainda impede a execução. O carregador reconhece todas as instruções antes de iniciar o laço. Já erros que dependem do estado da pilha ou das variáveis, como `stack underflow` e `undefined variable`, aparecem ao executar a instrução correspondente.

## 9. Rótulos e destinos

### 9.1 registrarRotulo

Ao ler `fim: HALT`, `adicionarLinha` chama `registrarRotulo("fim")` antes de colocar `HALT` em `codigo`. Por isso, `rotulos.put(nome, codigo.size())` associa o nome ao índice que essa mesma linha vai ocupar. O carregamento termina antes da execução, então uma instrução pode saltar para um rótulo definido mais adiante.

O nome precisa ter ao menos um caractere. O primeiro pode ser `_` ou uma letra reconhecida por `Character.isLetter(c)`. Depois dele, o laço aceita `_`, letras e dígitos reconhecidos por `Character.isLetterOrDigit(c)`. Por exemplo, `ação_2` é válido, `2fim` causa `invalid instruction` e uma segunda definição de `fim` causa `duplicate label`. O código examina um `char` por vez. Uma letra representada por dois `char` em UTF-16 fica fora dessa regra. Os nomes de `STORE` e `LOAD` são usados diretamente como chaves de `variaveis`.

### 9.2 destino

`destino(String argumento)` procura primeiro o nome no mapa `rotulos`. Se encontrar, devolve o índice guardado. Se o texto tiver o formato de um inteiro decimal com sinal opcional, converte o texto para `int` e chama `indiceDoEndereco`. Um nome desconhecido causa `undefined label`.

A consulta acontece quando o salto é tomado. Em `PUSH 1` seguido de `JZ ausente`, por exemplo, `JZ` desempilha o `1` e segue na linha seguinte. A execução desse par só consulta o rótulo se a condição for zero.

### 9.3 indiceDoEndereco

`indiceDoEndereco(int endereco)` exige um valor maior ou igual a zero, múltiplo de `BYTES_POR_LINHA`. O índice obtido por divisão pode chegar até `codigo.size()`. Esse último valor representa o fim do programa e encerra o laço. Um endereço negativo, desalinhado ou além do fim causa `invalid address`.

## 10. Linhas, índices e endereços

| Linha física do bytecode | Índice em `codigo` e `pc` | Endereço numérico |
| --- | --- | --- |
| 1 | 0 | 0 |
| 2 | 1 | 4 |
| 3 | 2 | 8 |
| 4 | 3 | 12 |
| 14 | 13 | 52 |

A relação é `endereço = (linha − 1) × 4`. A lista `codigo` usa diretamente o índice. Essa convenção de quatro bytes por linha foi inferida dos exemplos do enunciado. Em `CALL 12` o destino é a quarta linha. Em `CALL 52` é a décima quarta. [Exemplo com endereços numéricos](examples/numeric-addresses.bc)

Linhas vazias, linhas só de comentário e rótulos isolados viram `NOP`. Elas conservam sua posição. Inserir uma linha antes de um destino altera seu endereço numérico. Um salto por rótulo continua seguindo o nome registrado durante o carregamento.

## 11. O estado de Interpretador

| Campo | O que representa |
| --- | --- |
| `codigo` e `rotulos` | Lista das instruções na ordem das linhas e mapa de nomes de rótulos para índices dessa lista. |
| `pilha` e `topo` | Vetor de inteiros e índice do último elemento ocupado. A pilha guarda operandos e endereços de retorno. |
| `variaveis` | Mapa de nomes de variáveis para valores inteiros. |
| `pc` | Índice da próxima instrução a buscar. Começa em zero. |
| `otimizar` | Opção recebida no construtor. Habilita o cálculo prévio de blocos constantes durante o carregamento. |
| `instrucoesExecutadas` e `blocosOtimizados` | Quantidade de despachos e de blocos fundidos que foram executados. |
| `jaImprimiu` | Indica se `escrever` precisa separar a próxima saída da anterior com uma quebra de linha. |

No início de `executar`, a máquina aloca `new int[capacidade]` e cria o `Scanner entrada` que alimentará `READ`. O campo `topo` começa em `-1`.

### 11.1 Três lugares onde um inteiro pode estar

Na pilha, `7` pode ser o operando de `SUB`. Em `variaveis`, `x → 7` significa que `LOAD x` vai empilhar `7`. Em `rotulos`, `x → 7` significa que `JMP x` vai buscar a instrução de índice `7`. Uma variável e um rótulo podem compartilhar o nome `x` porque cada instrução consulta o mapa correspondente.

As variáveis pertencem ao programa inteiro. Quando uma função chamada por `CALL` faz `STORE x`, a próxima execução de `LOAD x` encontra o novo valor, inclusive depois de `RET`.

### 11.2 Como saber o que está na pilha

A quantidade de elementos é `topo + 1`. Se `topo >= 0`, eles ocupam os índices de `0` até `topo`, inclusive. A próxima posição livre é `topo + 1` enquanto esse número for menor que `pilha.length`. A capacidade padrão é de 1.024 inteiros e pode ser alterada com `--stack-size`.

## 12. empilhar e desempilhar

Os dois métodos usam `topo` como índice. Na primeira inserção, `++topo` transforma `-1` em `0` antes de gravar. Na retirada, `topo--` usa o índice atual para obter o valor e depois o diminui.

```java
void empilhar(int valor) {
    if (topo + 1 == pilha.length) {
        throw new ErroBytecode("stack overflow");
    }
    pilha[++topo] = valor;
}

int desempilhar() {
    if (topo < 0) {
        throw new ErroBytecode("stack underflow");
    }
    return pilha[topo--];
}
```

| Operação | Pilha depois | `topo` depois |
| --- | --- | --- |
| Estado inicial | `[]` | -1 |
| `empilhar(10)` | `[10]` | 0 |
| `empilhar(20)` | `[10, 20]` | 1 |
| `desempilhar()` devolve `20` | `[10]` | 0 |
| `empilhar(30)` | `[10, 30]` | 1 |

O `20` pode continuar escrito na posição `1` depois da retirada. Como `topo` passou a `0`, o próximo `empilhar` pode sobrescrever essa posição. Cada retirada verifica a pilha. Em `PUSH 7` seguido de `ADD`, a primeira retirada entrega o `7` e a segunda acusa `stack underflow`.

## 13. O laço executar

A ordem dentro de cada iteração explica por que `CALL` já sabe para onde voltar.

1. Enquanto `pc < codigo.size()`, buscar a instrução com `codigo.get(pc)`.
2. Incrementar `pc` para o índice da linha seguinte.
3. Se a instrução for `NOP`, voltar ao início do laço.
4. Incrementar `instrucoesExecutadas` e entrar no `switch` de `atual.nome`.
5. Executar a operação. Saltos e retornos podem trocar `pc`. Um `PUSH` com bloco otimizado pode avançar outras duas posições. `HALT` sai do método.

No `switch`, `break` devolve o controle ao laço para a próxima busca. Atingir `pc == codigo.size()` também encerra o programa.

### 13.1 A próxima linha no momento da chamada

Se a máquina busca um `CALL` no índice `4`, `pc++` já deixa `pc = 5`. O retorno empilhado é `5 × 4 = 20`, endereço da linha que vem depois da chamada. Ao executar `RET`, a conversão inversa permite buscar o índice `5`.

### 13.2 O que as estatísticas contam

`instrucoesExecutadas` conta cada passagem pelo `switch`. Isso inclui `HALT` e uma operação que causa erro durante a execução. `NOP` fica fora porque o `continue` ocorre antes do incremento. Um bloco otimizado ocupa três posições no código, mas uma passagem pelo `switch` quando o primeiro `PUSH` aproveita o valor calculado.

`blocosOtimizados` aumenta quando a execução usa esse valor. Um bloco dentro de um laço pode contribuir várias vezes. Ambos os campos são `long` e aparecem em `stderr` quando `--stats` está ligado e o programa terminou de carregar.

## 14. Comportamento de cada grupo de instruções

### 14.1 PUSH, POP e NEG

`PUSH` empilha `atual.valor`. `POP` desempilha e descarta o resultado. `NEG` desempilha um valor e empilha seu negativo. Com `[2, 5]`, por exemplo, o estado depois de `NEG` é `[2, -5]`.

### 14.2 Operações binárias e calcular

O `default` do `switch` recebe as operações binárias já reconhecidas no carregamento. O topo é o operando da direita. Com `[10, 3]`, `SUB` retira `3`, depois `10`, e empilha `10 - 3 = 7`.

```java
int direito = desempilhar();
int esquerdo = desempilhar();
empilhar(calcular(atual.nome, esquerdo, direito));
```

O enunciado considera uma máquina sem registradores livres para guardar operandos entre instruções. Aqui, `direito` e `esquerdo` guardam os valores só durante essa conta. A instrução seguinte que precisar do resultado terá de buscá-lo na pilha.

| Operações | Resultado de `calcular(operador, a, b)` |
| --- | --- |
| `ADD`, `SUB`, `MUL` | Respectivamente `a + b`, `a - b`, `a * b`. |
| `DIV`, `MOD` | Quociente inteiro `a / b` ou resto `a % b`. Com `b == 0` ocorre `div by zero`. |
| `EQ`, `NEQ` | Testam igualdade ou diferença entre `a` e `b`. |
| `LT`, `GT`, `LE`, `GE` | Testam, nessa ordem, `a < b`, `a > b`, `a <= b` e `a >= b`. |

Cada comparação produz `1` para verdadeiro ou `0` para falso. A divisão inteira trunca em direção a zero, de modo que `-8 / 3` dá `-2`. O resto de `-8 % 3` também é `-2`. O método `calcular` é usado tanto pelo laço quanto por `dobrarUltimosPush`.

### 14.3 Limites da aritmética

O `int` vai de `-2147483648` a `2147483647`. A soma `2147483647 + 1` produz `-2147483648` pela aritmética de 32 bits do Java. Negar `Integer.MIN_VALUE` ou dividi-lo por `-1` também produz `Integer.MIN_VALUE`.

Um literal como `PUSH 2147483648` gera `invalid value` quando o texto é convertido para `int`. Já `stack overflow` significa que o vetor da pilha ficou sem posições livres.

### 14.4 STORE e LOAD

`STORE x` desempilha e grava o valor em `variaveis`, substituindo o anterior se `x` já existia. `LOAD x` consulta o mapa e empilha uma cópia. Se `get` devolver `null`, a variável está indefinida e ocorre `undefined variable`. O inteiro zero pode ser guardado e carregado normalmente.

### 14.5 JMP, JZ e JNZ

`JMP` atribui o destino a `pc`. `JZ` e `JNZ` desempilham a condição mesmo quando o salto não acontece. `JZ` salta com zero e `JNZ` salta com qualquer valor diferente de zero, inclusive um negativo. Em um laço, `GT` pode produzir a condição que `JZ` vai consumir.

### 14.6 CALL e RET

`CALL` consulta o destino, empilha `pc * BYTES_POR_LINHA` e desvia para o início da função. `RET` desempilha um inteiro e usa `indiceDoEndereco` para convertê-lo no próximo `pc`.

Os retornos ficam na **mesma pilha dos valores**. A função precisa deixar seu endereço de retorno no topo quando chega a `RET`. Um temporário esquecido ali será interpretado como endereço. Se passar pela validação, a execução segue na linha indicada. Se for inválido, ocorre `invalid address`.

Em chamadas aninhadas ou recursivas, cada `CALL` ocupa outra vaga com seu endereço de retorno. Todos os desvios passam pelo mesmo `while` de `executar` e usam o mesmo mapa de variáveis.

### 14.7 PRINT

`PRINT` verifica `topo >= 0` e envia `pilha[topo]` para `escrever`. Dois `PRINT` seguidos podem imprimir o mesmo número, porque o topo continua ocupado. Em pilha vazia, `PRINT` segue sem gerar saída. Em um laço, `POP` depois de `PRINT` libera a vaga se o valor já tiver cumprido seu papel.

### 14.8 READ

`READ` obtém o próximo token do `Scanner entrada` e chama `lerInteiro` antes de empilhar o valor. A falta de um token, um valor como `3.5` ou um número fora do intervalo de `int` causa `invalid input`. Um valor válido ainda precisa de espaço na pilha.

Quando código e dados chegam juntos pela entrada padrão, `lerDados` remove os comentários das linhas de dados antes da execução. Quando o bytecode vem de um arquivo, `READ` usa o `Scanner` sobre a entrada padrão diretamente. Nesse modo, um `#` digitado no terminal pode chegar a `READ` como token inválido.

### 14.9 HALT e NOP

`HALT` retorna de `executar`. `NOP` leva à próxima busca após o incremento normal de `pc` e mantém a pilha e as variáveis como estavam.

## 15. Exemplos completos passo a passo

Nas tabelas, `pc` é o índice interno da próxima instrução. O topo da pilha aparece à direita. As simulações usam o modo normal.

### 15.1 Aritmética e variável

```text
PUSH 3
PUSH 5
ADD
STORE x
LOAD x
PRINT
HALT
```

| Índice buscado | Instrução | Pilha depois | Variáveis depois | `pc` depois | Saída nova |
| --- | --- | --- | --- | --- | --- |
| 0 | `PUSH 3` | `[3]` | `{}` | 1 | — |
| 1 | `PUSH 5` | `[3, 5]` | `{}` | 2 | — |
| 2 | `ADD` | `[8]` | `{}` | 3 | — |
| 3 | `STORE x` | `[]` | `{x=8}` | 4 | — |
| 4 | `LOAD x` | `[8]` | `{x=8}` | 5 | — |
| 5 | `PRINT` | `[8]` | `{x=8}` | 6 | `8` |
| 6 | `HALT` | `[8]` | `{x=8}` | 7 (encerra) | — |

`STORE` transfere o valor para o mapa. `LOAD` deixa o valor disponível na variável e também no topo da pilha.

### 15.2 Comparação e salto

```text
PUSH 2
PUSH 5
LT
JZ fim
PUSH 99
PRINT
fim:
HALT
```

Depois dos dois `PUSH`, a pilha é `[2, 5]`. `LT` calcula `2 < 5` e a transforma em `[1]`. `JZ` retira esse `1` e segue para o índice `4`. O programa imprime `99`.

Se a primeira linha for alterada para `PUSH 8`, `LT` produzirá `0`. `JZ` consumirá esse zero e mudará `pc` para `6`, a posição de `fim:`. O `NOP` do rótulo levará a `HALT`, com saída vazia.

### 15.3 Função com resultado em variável

Cada linha do trecho ocupa uma posição na lista, inclusive `soma:`.

```text
PUSH 3
STORE a
PUSH 4
STORE b
CALL soma
LOAD r
PRINT
HALT
soma:
LOAD a
LOAD b
ADD
STORE r
RET
```

Após as quatro primeiras instruções, a pilha está vazia e `variaveis` contém `{a=3, b=4}`. O rótulo `soma` foi registrado no índice `8`, correspondente ao endereço `32`.

| Índice buscado | Instrução | Pilha depois | `pc` depois | Explicação |
| --- | --- | --- | --- | --- |
| 4 | `CALL soma` | `[20]` | 8 | O retorno é o endereço `5 × 4 = 20`. |
| 8 | `soma:` | `[20]` | 9 | O rótulo isolado ocupa uma posição com `NOP`. |
| 9 | `LOAD a` | `[20, 3]` | 10 | Carrega o primeiro valor. |
| 10 | `LOAD b` | `[20, 3, 4]` | 11 | Carrega o segundo valor. |
| 11 | `ADD` | `[20, 7]` | 12 | Soma os dois operandos acima do retorno. |
| 12 | `STORE r` | `[20]` | 13 | Guarda `7` em `r` e expõe o endereço de retorno. |
| 13 | `RET` | `[]` | 5 | Retira `20` e converte o endereço para índice com `20 / 4`. |
| 5 | `LOAD r` | `[7]` | 6 | Recupera o resultado da função. |
| 6 | `PRINT` | `[7]` | 7 | Imprime `7`. |
| 7 | `HALT` | `[7]` | 8 (encerra) | Encerra antes de entrar outra vez na função. |

Se `STORE r` fosse substituído por `PRINT`, a função imprimiria `7` e deixaria `[20, 7]` na pilha. Em seguida, `RET` retiraria `7` e produziria `invalid address`, pois o endereço precisa ser múltiplo de quatro.

### 15.4 O terceiro par de entrada e saída

O arquivo começa com `PUSH 0`, `PUSH 0`, `EQ`, `JZ 28`, `PRINT` e `HALT`. `EQ` transforma `[0, 0]` em `[1]`. `JZ` retira o `1` e segue na próxima linha. Como a pilha ficou vazia, `PRINT` não emite nada. `HALT` encerra a execução antes de `PUSH 100`, o que explica o arquivo de saída vazio. [Entrada in3](tests/TESTS/in3) · [Saída out3](tests/TESTS/out3)

## 16. A otimização de constantes

Com `--optimize` ligado, o interpretador pode executar dois `PUSH` consecutivos e a operação binária seguinte em um único passo. No exemplo da soma, acompanhe o que acontece entre a leitura de `ADD` e a execução do primeiro `PUSH`. [Bytecode da soma](examples/optimization/01-add.bc)

| Momento | O que acontece com `PUSH 3`, `PUSH 5` e `ADD` |
| --- | --- |
| Leitura de `ADD` | `adicionarLinha` identifica uma operação binária. Antes de acrescentá-la a `codigo`, chama `dobrarUltimosPush`. As duas últimas instruções já guardadas são os dois `PUSH`. |
| Cálculo | `calcular("ADD", 3, 5)` devolve `8`. Esse número fica no campo `resultadoDoBloco` do primeiro `PUSH`. O campo é um `Integer`. O valor `null` significa que a instrução deve seguir o caminho normal. Um resultado igual a zero também pode ser guardado. |
| Execução do primeiro `PUSH` | `empilhar(atual.valor)` coloca `3` na pilha. Havendo espaço para o segundo valor, a VM troca o `3` do topo por `8` e incrementa `blocosOtimizados`. |
| Próxima instrução | Ao buscar o primeiro `PUSH`, `pc` já avançou para o segundo. Agora `pc += 2` passa por cima do segundo `PUSH` e de `ADD`. A próxima instrução é `PRINT`. |

### 16.1 Por que o segundo PUSH precisa caber?

Considere este programa da suíte. O endereço de retorno e os operandos disputam espaço na mesma pilha.

```text
CALL subtrair
HALT
subtrair: PUSH 7
PUSH 8
SUB
PRINT
POP
RET
```

| Capacidade | Pilha após `CALL` e `PUSH 7` | Execução com `--optimize --stats` |
| --- | --- | --- |
| 3 | `[4, 7]` | Ainda há uma vaga. A VM coloca `-1` no topo, pula duas instruções e imprime `-1`. `POP` deixa o retorno `4` no topo para `RET`. São 6 despachos e 1 bloco otimizado. |
| 2 | `[4, 7]` | A pilha está cheia. O segundo `PUSH` executa no passo seguinte e acusa `# error: stack overflow`. São 3 despachos e 0 blocos otimizados. |

A condição `topo + 1 < pilha.length` é avaliada **depois** de empilhar o primeiro valor. Ela faz a versão otimizada respeitar o mesmo limite que a sequência original.

### 16.2 O que acontece com saltos e divisões por zero?

As três instruções continuam nas mesmas posições de `codigo`. Se um salto chegar ao segundo `PUSH` ou diretamente à operação, a VM executa a partir dali usando a pilha que o programa tiver naquele momento. Uma linha vazia ou só de comentário entre os dois `PUSH` vira `NOP` e interrompe a sequência candidata.

Para `DIV` e `MOD` com segundo valor zero, `dobrarUltimosPush` deixa o cálculo para a execução. Assim, um `JMP` pode pular uma divisão por zero e o programa continua. Se o fluxo alcançar a divisão, `calcular` produz `# error: div by zero` naquele ponto.

### 16.3 Como demonstrar o efeito

```powershell
java -cp build Main --stats examples/optimization/01-add.bc
java -cp build Main --optimize --stats examples/optimization/01-add.bc
```

Os dois comandos imprimem `8` em `stdout`. A primeira execução conta cinco despachos, um para cada instrução. A segunda conta três, correspondentes ao bloco, a `PRINT` e a `HALT`. As estatísticas vão para `stderr`.

| Arquivo | Operação | Saída nos dois modos | Despachos normal / otimizado |
| --- | --- | --- | --- |
| [01-add.bc](examples/optimization/01-add.bc) | `3 + 5` | `8` | 5 / 3 |
| [02-subtract.bc](examples/optimization/02-subtract.bc) | `20 - 7` | `13` | 5 / 3 |
| [03-multiply.bc](examples/optimization/03-multiply.bc) | `6 × 7` | `42` | 5 / 3 |
| [04-divide.bc](examples/optimization/04-divide.bc) | `17 / 3` | `5` | 5 / 3 |
| [05-compare.bc](examples/optimization/05-compare.bc) | `4 < 9` | `1` | 5 / 3 |

A medida usada no TP é a quantidade de instruções despachadas no laço da VM. Para medir tempo total também seria preciso contar o trabalho de carregar o programa e calcular as constantes.

## 17. Métodos auxiliares e tratamento de erros

### 17.1 Reconhecer e converter inteiros

`inteiroDecimal` verifica se o texto tem um sinal opcional (`+` ou `-`) seguido de pelo menos um dígito entre `0` e `9`. `linhaDeInteiros` aplica essa regra a cada palavra de uma linha. Esses métodos reconhecem a **forma** de um número. Para saber se o valor cabe em 32 bits, `lerInteiro` chama `Integer.parseInt`. Por exemplo, `2147483648` tem forma decimal válida, mas é grande demais para um `int`.

O segundo argumento de `lerInteiro` informa o erro que deve ser comunicado se a conversão falhar. O mesmo texto fora de faixa recebe mensagens diferentes conforme o que o programa tentava fazer.

| Onde aparece `2147483648` | Mensagem em `stdout` |
| --- | --- |
| `PUSH 2147483648` | `# error: invalid value` |
| `JMP 2147483648` | `# error: invalid address` |
| Dado consumido por `READ` | `# error: invalid input` |

### 17.2 Comentários e dados de entrada

`semComentario` devolve a parte da linha anterior ao primeiro `#`. Durante o carregamento, `PUSH 3 # parcela` vira `PUSH 3`. Quando código e dados chegam pela entrada padrão, `lerDados` usa a mesma regra para reunir os valores que `READ` vai consumir. Assim, depois do separador `---`, a linha `7 # idade` fornece o valor `7`.

### 17.3 Onde um erro pode ocorrer

| Situação | Quem detecta | Efeito observado |
| --- | --- | --- |
| Opção de terminal inválida | `Opcoes` | `main` escreve o motivo e a ajuda em `stderr` e encerra com código 2. |
| Instrução desconhecida, aridade errada ou `PUSH` inválido | `adicionarLinha` ou o construtor de `Instrucao` | O carregamento termina com `invalid instruction` ou `invalid value`. |
| Rótulo já registrado | `registrarRotulo` | `duplicate label` durante o carregamento. |
| Empilhar com a pilha cheia ou desempilhar com a pilha vazia | `empilhar` e `desempilhar` | `stack overflow` ao empilhar ou `stack underflow` ao desempilhar. |
| Variável ausente | `LOAD` | `undefined variable`. |
| Divisor zero | `calcular` em `DIV` e `MOD` | `div by zero` quando a instrução é executada. |
| Destino inválido | `destino` ou `indiceDoEndereco` | `undefined label` para um rótulo ausente ou `invalid address` para um endereço numérico inválido. |
| Dado ausente ou inválido | `READ` e `lerInteiro` | `invalid input`. |
| Falha ao abrir ou ler o arquivo de bytecode | `main`, ao capturar `IOException` | `# error: cannot read input` em `stdout` e código 1. |

Os métodos do interpretador lançam `ErroBytecode`, uma classe que estende `RuntimeException`. `main` captura a exceção, acrescenta `# error: ` à mensagem e encerra com código 1. O momento da falha faz diferença. Um `PUSH` malformado depois de `HALT` ainda impede o carregamento de todo o programa. Já um `JZ` só consulta o destino se a condição retirada for zero.

## 18. Como o interpretador escreve a saída

`PRINT` consulta `pilha[topo]` quando `topo >= 0`. A escrita fica em `Interpretador.escrever`, que usa o campo `jaImprimiu` para inserir `\n` **entre** os resultados. A primeira saída começa diretamente pelo valor. A última termina no seu último caractere. Depois de cada escrita, `System.out.flush()` envia os dados pendentes ao destino.

Se o programa imprimir `7` e depois executar uma divisão por zero, o `7` já saiu. `main` usa o mesmo método para escrever o erro, então o resultado completo em `stdout` é `7\n# error: div by zero`. O código de saída é 1. Com `--stats`, os contadores seguem em `stderr` depois da execução, inclusive se ela terminou por um erro. Um erro durante o carregamento ocorre antes de haver instruções executadas e o programa omite esses contadores.

## 19. Custos e limites da implementação

Considere um programa com `N` linhas de código e capacidade de pilha `S`.

- **Carregamento.** Cada linha de bytecode produz uma posição na lista `codigo`. Com `--optimize`, ao reconhecer uma operação binária, `dobrarUltimosPush` olha no máximo as duas instruções anteriores e, se puder, guarda o resultado na primeira. O trabalho extra por operação é constante e as posições de salto são preservadas.
- **Execução.** Empilhar, desempilhar, consultar o topo e calcular uma operação sobre inteiros têm custo constante. Consultar uma variável ou um rótulo no `HashMap` tem custo esperado constante para nomes de tamanho limitado. O tempo total depende de quantas instruções a VM visita. Um `JMP 0` na primeira linha pode repetir indefinidamente.
- **Memória.** O vetor `pilha` reserva `S` inteiros ao iniciar a execução. Além das `N` posições de código, a VM armazena os argumentos das instruções, os rótulos e as variáveis. Se código e dados chegam juntos pela entrada padrão, os dados de `READ` também ficam em memória antes de começar a execução.
- **Chamadas.** Todas as funções compartilham o mapa `variaveis` e a pilha de dados. Cada `CALL` ativo ocupa uma posição da pilha com seu endereço de retorno. Por isso, o limite de recursão depende também de quantos valores o programa deixou empilhados.

## 20. Como os testes funcionam

Na pasta do TP, no PowerShell, compile e rode a suíte com os comandos abaixo. O script cria `build` se necessário. O executor inicia a partir dessa pasta para encontrar os pares de entrada e saída. [Script de compilação](compilar.cmd) · [Executor dos testes](tests/InterpreterTest.java)

```powershell
.\compilar.cmd
java -cp build InterpreterTest
```

### 20.1 Pares de referência e grupos da suíte

`suppliedFixtures` lê os 16 pares numerados de `in1`/`out1` a `in16`/`out16`. Cada entrada roda no modo normal e com `--optimize`. A comparação de `stdout` é exata, inclusive para o `out3`, que está vazio. Para descobrir o código de saída esperado, a suíte olha a **última linha** do `outN`. Se ela começar com `# error:`, o esperado é 1. Isso importa no caso 11, que imprime seis valores antes de falhar em `LOAD`. [Pares de referência](tests/TESTS) · [Saída do caso 11](tests/TESTS/out11)

| Grupo | O que vale observar |
| --- | --- |
| `arithmeticAndComparison` | Ordem de `SUB`, `DIV` e `MOD`, sinais, comparações, overflow de `int` e divisor zero. |
| `stackAndVariables` | Efeito de `PRINT` sobre o topo, limites de capacidade e leitura de variáveis. |
| `controlFlow` | Saltos condicionais, rótulos, endereços em bytes e fim do programa. |
| `functions` | Endereço de retorno na pilha, chamadas aninhadas e recursão. |
| `inputAndParsing` | Dados de `READ`, arquivo de bytecode separado, reconhecimento das instruções e entradas inválidas. |
| `optimization` | Resultados e erros nos dois modos, saltos para o meio de um bloco e contadores de execução. |

### 20.2 Cinco casos para explicar na entrevista

| Caso | Resultado esperado | O que o caso demonstra |
| --- | --- | --- |
| `CALL` é a última linha do programa | A função imprime `7` e `RET` encerra a execução ao voltar. | O endereço imediatamente depois da última instrução é um retorno válido. |
| Dois `READ` com `-3` e `+5` separados por comentários, sem `---` | `SUB` empilha `-8` e `PRINT` o escreve. | A primeira linha numérica inicia os dados, os comentários são removidos e a ordem dos operandos é preservada. |
| `CALL subtrair` com capacidade 3 | A função imprime `-1`. Com otimização, são 6 despachos e 1 bloco otimizado. | Cabem o endereço de retorno e os operandos `7` e `8`. |
| A mesma chamada com capacidade 2 | `# error: stack overflow`. Com otimização, são 3 despachos e 0 blocos otimizados. | O segundo `PUSH` precisa executar e acusa o estouro. |
| Um `JMP` pula `PUSH 1`, `PUSH 0` e `DIV` | O programa imprime `9`. | A análise das constantes mantém a divisão por zero para o momento em que o fluxo alcançar a instrução. |

### 20.3 Como a suíte observa o programa

O método `run` de `InterpreterTest` usa `ProcessBuilder` para iniciar outro processo Java com a classe `Main`. Ele escreve a entrada em um arquivo temporário, redireciona `stdin`, `stdout` e `stderr` e aguarda até 30 segundos. Ao terminar, lê os dois arquivos de saída e guarda os textos e o código de saída do processo em `Result`.

`checkBoth` executa um caso nas duas modalidades. A cada execução, `check` compara a saída do programa, o código de saída e o texto de `stderr`. O método `assertEquals` soma uma verificação a `checks` e, se houver diferença, registra o esperado e o obtido e incrementa `failures`. Uma comparação que falha ainda permite executar as seguintes. Ao fim, o executor lança `AssertionError` se houve falhas. Nos testes específicos de estatísticas, `normalizeStats` padroniza as quebras de linha dos contadores.

### 20.4 Como interpretar o resultado

Na execução verificada em **9 de dezembro de 2026**, **878 das 882 verificações passaram**. Os 16 pares de referência coincidiram nos dois modos, totalizando 32 execuções. Cada uma fez três verificações, o que representa 96 das 882. Os cinco casos da tabela acima também passaram.

As quatro falhas pertencem ao **mesmo programa com BOM**, a marca opcional `U+FEFF` no início de um texto UTF-8. O teste começa com essa marca antes de `# inicio`. `semComentario` descarta o comentário, mas a marca permanece e chega a `adicionarLinha`, que a rejeita como instrução desconhecida. O esperado era imprimir `42` e sair com código 0. O obtido foi `# error: invalid instruction` e código 1. São duas diferenças em cada modo. Para reproduzir os demais exemplos do guia, salve o bytecode em UTF-8 sem BOM.

## 21. O que veio do enunciado e o que foi uma decisão

| Comportamento | Fundamentação |
| --- | --- |
| Interpretar bytecode em uma pilha limitada, com variáveis, saltos e funções | O enunciado descreve essa máquina e sugere um mapa para a memória de variáveis. |
| Ler bytecode textual UTF-8 e produzir saída padrão | São os canais estabelecidos para a entrega. |
| `STORE` retira, `LOAD` empilha, `CALL` empilha o retorno e `RET` o retira | Esses efeitos estão descritos na especificação das instruções. |
| `PRINT` preserva o topo | O exemplo que executa `PRINT`, `POP` e `RET` depende desse comportamento. O terceiro par de referência também prevê saída vazia quando a pilha está vazia. |
| Aritmética de 32 bits com o comportamento de `int` do Java | O caso 8 verifica o resultado de `2147483647 + 1`. |
| Cada linha ocupa um endereço de quatro bytes | Convenção inferida de `CALL 12` e `CALL 52` no exemplo numérico e exercitada também no par 16. |
| Pilha padrão de 1.024 inteiros e opção `--stack-size` | Escolhas da implementação para concretizar a capacidade limitada. |
| Separador `---` ou primeira linha numérica para dados de `READ` | Convenções para usar o mesmo fluxo de entrada para código e dados. |
| Mensagens de erro e `--stats` | As saídas de referência fixam o texto dos erros que elas exercitam. A implementação também define códigos de saída e contadores para diagnosticar as execuções. |
| Otimização de operações sobre duas constantes | É a técnica escolhida para o item extra do enunciado. Os cinco exemplos de otimização permitem comparar os contadores. |

## 22. Perguntas para treinar a entrevista

Tente responder olhando primeiro para o [código do interpretador](Main.java). Depois confira sua previsão com as respostas.

### Como o texto vira um programa?

`main` lê as opções, cria um `Interpretador` e chama `carregarPrograma`. Cada linha de código chega a `adicionarLinha`, que registra rótulos, confere o nome e os argumentos e adiciona uma `Instrucao` a `codigo`. Quando a leitura termina, `executar` começa com `pc` igual a zero.

### Como a VM sabe que PUSH exige um argumento e ADD usa dois operandos?

`PUSH` está em `COM_ARGUMENTO`, então a linha precisa conter um valor após o nome. `ADD` pertence a `BINARIAS`, é escrito sozinho e busca os dois operandos na pilha. `PUSH 3` é válido e `ADD 3` dá `invalid instruction` durante o carregamento.

### Por que uma lista e dois mapas?

`codigo` preserva a ordem das linhas e permite buscar uma instrução pelo índice `pc`. `rotulos` associa um nome a um índice de linha. `variaveis` associa um nome ao valor salvo por `STORE`.

### Se topo vale 1, quantos valores estão na pilha?

Dois. Eles estão em `pilha[0]` e `pilha[1]`. `empilhar` verifica a capacidade, incrementa `topo` e grava o novo valor. `desempilhar` lê a posição atual e depois decrementa `topo`. Quando `topo == -1`, a pilha está vazia. A capacidade é `pilha.length`.

### Por que a ordem dos dois desempilhamentos importa?

Com `[10, 3]` na pilha, `SUB` retira primeiro `3`, o operando `direito`, e depois `10`, o `esquerdo`. `calcular` recebe os argumentos nessa ordem matemática e devolve `10 - 3 = 7`. O resultado volta para a pilha.

### O que acontece ao executar PRINT duas vezes?

Se o topo vale `7`, aparecem duas linhas com `7`. `PRINT` consulta `pilha[topo]` e preserva esse valor. Se a pilha está vazia, ambos os comandos terminam sem produzir saída.

### Como um salto pode usar um rótulo escrito depois dele?

O mapa `rotulos` já está completo quando a execução começa. `destino` consulta o mapa quando o salto é tomado. Em `JZ` ou `JNZ`, a condição sai da pilha mesmo quando a execução segue para a próxima linha.

### Qual endereço CALL guarda se estiver na primeira linha?

Guarda `4`. Ao buscar a instrução de índice `0`, o laço já incrementou `pc` para `1`. O retorno em bytes é `1 × 4`. `RET` desempilha esse endereço e `indiceDoEndereco` o converte de volta ao índice `1`.

### O que uma chamada recursiva acrescenta ao estado?

Cada `CALL` empilha mais um retorno. A próxima chamada usa a mesma pilha e o mesmo mapa `variaveis`. Se a função deixar um resultado acima do retorno, `RET` tentará interpretar esse resultado como endereço.

### Qual é a diferença entre HALT, EOF e chegar ao fim da lista?

EOF encerra a leitura de um fluxo. `HALT` encerra a execução quando o laço alcança a instrução. A execução também termina quando `pc == codigo.size()`. É por isso que um `CALL` escrito na última linha pode voltar para logo depois do programa e terminar normalmente.

### Por que o limite da pilha importa na otimização?

Trace `CALL subtrair` com capacidades 2 e 3 na seção 16. Ao executar o primeiro `PUSH` da função, uma posição já pertence ao retorno. A VM só usa `resultadoDoBloco` quando o segundo operando também caberia.

### Como testar o interpretador pelo mesmo caminho usado no terminal?

`InterpreterTest` inicia um processo `java Main` com o classpath da suíte e redireciona os três fluxos. Compara o texto em `stdout`, o código de saída e o texto em `stderr`. Um programa pode imprimir valores antes de falhar, e todos continuam fazendo parte da saída esperada. [Executor de testes](tests/InterpreterTest.java)

### Como acrescentar uma instrução DUP como exercício?

Defina `DUP` como instrução sem argumento textual, trate seu nome em `executar` e empilhe uma cópia do topo. Os três casos para testar seriam uma pilha com espaço, uma pilha vazia e uma pilha cheia. Na linguagem implementada hoje, escrever `DUP` produz `invalid instruction`.

### O que acontece com um laço infinito que mantém a mesma altura da pilha?

A VM continua executando enquanto `pc` apontar para o código. A capacidade limita os valores empilhados. O limite de tempo usado por `InterpreterTest` pertence ao executor dos testes.

## 23. Exercícios para resolver no papel

Para cada trecho, anote a pilha após cada instrução, a saída e o ponto de parada. Considere a capacidade padrão e a execução normal, exceto quando indicado.

### Exercício A — ordem dos operandos

```text
PUSH 5
PUSH 10
SUB
NEG
PRINT
```

### Exercício B — impressão preserva o topo

```text
PUSH 7
PRINT
PUSH 2
ADD
PRINT
```

### Exercício C — salto condicional

```text
PUSH 0
JNZ fim
PUSH 50
PRINT
fim:
HALT
```

### Exercício D — retorno sem limpar o resultado

```text
CALL funcao
HALT
funcao:
PUSH 7
PRINT
RET
```

### Exercício E — otimização e capacidade

Execute mentalmente o trecho abaixo com `--stack-size 1`, primeiro no modo normal e depois com `--optimize`.

```text
PUSH 2
PUSH 3
ADD
PRINT
```

### Exercício F — análise antes da execução

```text
PUSH 9
PRINT
HALT
BOGUS
```

### Gabarito comentado

- **A.** As pilhas são `[5]`, `[5, 10]`, `[-5]`, `[5]` e `[5]`. `SUB` calcula `5 - 10` e `NEG` troca o sinal. A saída é `5`.
- **B.** O primeiro `PRINT` escreve `7` e mantém `[7]`. Após `PUSH 2` e `ADD`, a pilha fica `[9]`. A saída é `7\n9`, com uma quebra de linha entre os valores.
- **C.** `JNZ` retira o zero e segue adiante. O programa imprime `50`, passa pelo rótulo e encerra em `HALT`.
- **D.** `CALL` empilha o retorno `4`. A função chega a `[4, 7]` e imprime `7`. `RET` retira `7` e tenta voltar para um endereço desalinhado. A saída é `7\n# error: invalid address`.
- **E.** Nos dois modos o segundo `PUSH` causa `# error: stack overflow`. Com a otimização ligada, após o primeiro `PUSH` a única posição já está ocupada e a VM deixa o segundo executar.
- **F.** A saída é `# error: invalid instruction`. `adicionarLinha` encontra `BOGUS` ainda no carregamento. A execução nem chega ao primeiro `PUSH`.

## 24. Preparação prática para apresentar o código

Abra o terminal na pasta do TP. No PowerShell, estes comandos compilam o projeto e executam o exemplo de chamadas com endereços numéricos.

```powershell
.\compilar.cmd
java -cp build Main examples/numeric-addresses.bc
```

1. **Explique o `7` impresso.** No arquivo, localize `CALL 12` e `CALL 52`. Marque na pilha os retornos `4` e `36`. A função interna carrega `3` e `4`, soma e imprime `7`. Mostre por que o `POP` depois de `PRINT` deixa `36` no topo para o primeiro `RET`. [Programa com os dois CALL](examples/numeric-addresses.bc)
2. **Mostre o limite de capacidade.** Use a função `subtrair` da seção 16. Desenhe a pilha no segundo `PUSH` com duas e com três vagas. Compare as previsões com as asserções da suíte. [Testes de otimização](tests/InterpreterTest.java)
3. **Mostre o efeito de `--optimize`.** Use os dois comandos com `--stats` da seção 16. `stdout` traz o resultado do bytecode e `stderr` traz a contagem. Como `stdout` termina no último dígito, o terminal pode mostrar a primeira estatística logo após o `8`.
4. **Leia uma saída esperada que termina em erro.** No par 11, o programa imprime vários valores antes de tentar carregar uma variável indefinida. Explique por que o teste espera tanto os valores quanto a mensagem final e o status `1`. [Entrada](tests/TESTS/in11) e [saída esperada](tests/TESTS/out11)
