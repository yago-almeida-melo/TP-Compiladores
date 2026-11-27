# Guia técnico do interpretador de bytecode

O interpretador lê um programa em texto pela entrada padrão, resolve os rótulos, otimiza os saltos e executa as instruções em uma máquina de pilha. Todo o código Java está em [Main.java](Main.java). As referências a linhas neste guia apontam para esse arquivo. Para acompanhar com a numeração no terminal, use `nl -ba Main.java`.

O arquivo declara seis classes e o enum `Operacao`. Apenas `Main` é pública. Os imports das linhas 1–4 dão suporte à leitura em UTF-8. Os das linhas 5–13 fornecem as listas, os mapas, a separação de palavras, a identificação de padrões e o tipo `Consumer` usado para encaminhar a saída.

## 1. Ponto de entrada e saída do programa

O percurso de uma instrução começa na linha 26, onde `entrada.lerCodigo()` lê o texto e `Montador.montar(...)` devolve um vetor de instruções. A linha 27 ajusta destinos de saltos nesse vetor. A linha 28 entrega o vetor à máquina virtual para execução. [Main.java, linhas 15–41](Main.java#L15)

| Método | Linhas | O que acontece |
|---|---|---|
| `Main.main(String[] args)` | 18–20 | É o ponto de entrada da JVM. Cria uma instância de `Main` e chama `executar()`. O bytecode vem de `System.in`, portanto o método dispensa os argumentos de linha de comando. |
| `Main.executar()` | 22–32 | As linhas 23–25 decodificam os bytes de `System.in` como UTF-8 e criam um leitor de linhas. A linha 28 reutiliza a mesma `Entrada` para que `READ` tenha acesso aos dados que vêm após o código. A referência `this::imprimir` indica qual método a máquina deve chamar para escrever. O bloco `try` fecha o leitor ao terminar. |
| `Main.imprimir(String linha)` | 16 e 34–40 | O campo `primeiraLinha` começa em `true`. A partir da segunda chamada, a linha 36 escreve uma quebra **antes** da mensagem. Assim, dois resultados aparecem em linhas distintas e a saída termina no último caractere impresso. |

Nas linhas 29–30, um erro de montagem ou execução representado por `IllegalArgumentException` encerra o processamento e aparece na saída padrão com o prefixo `# error: `. Se o programa já imprimiu um valor, a mensagem ocupa a linha seguinte. Falhas de E/S do Java, do tipo `IOException`, são propagadas por `throws`.

## 2. Como a entrada distingue código e dados

Tanto o programa quanto os inteiros consumidos por `READ` chegam pelo mesmo leitor. A regra da linha 44 é que a primeira linha iniciada por um inteiro decimal, com sinal opcional, seguido de espaço em branco ou fim de linha, inicia a área de dados. Por exemplo, `PUSH -3` é código e `-3 8` fornece dois valores para leitura. Todas as funções do programa precisam aparecer antes dos dados. [Main.java, linhas 43–85](Main.java#L43)

| Método | Linhas | Decisões importantes |
|---|---|---|
| `Entrada(BufferedReader leitor)` | 44–50 | Guarda o leitor recebido. O campo `dados` começa com um `StringTokenizer` vazio e, mais tarde, guarda os valores ainda disponíveis na linha de dados atual. |
| `Entrada.lerCodigo()` | 52–68 | A linha 55 lê até o fim da entrada ou até encontrar dados. As linhas 56–58 removem uma eventual marca UTF-8 inicial (BOM). Após a limpeza, as linhas 60–62 guardam os primeiros dados e interrompem a leitura do código. A linha 65 acrescenta cada linha de código à lista, inclusive as vazias. |
| `Entrada.lerInteiro()` | 70–79 | A linha 71 verifica se ainda há valores na linha atual. Quando acabam, as linhas 72–76 leem outra linha, pulando as vazias ou formadas só por comentário. A linha 78 consome exatamente um valor e o converte para `int`. Um `READ` que alcança o fim da entrada gera `missing input`. |
| `Entrada.limpar(String linha)` | 81–84 | Localiza o primeiro `#`, descarta o comentário até o fim da linha e remove os espaços das extremidades com `strip()`. Assim, `PUSH 7 # valor inicial` chega ao montador como `PUSH 7`. |

## 3. O que uma instrução guarda

`Operacao` enumera os opcodes nas linhas 87–93. Cada elemento de `Instrucao[] programa` combina um desses opcodes com os campos `argumento` e `variavel`. Os campos são `final`, por isso o otimizador substitui o objeto quando precisa mudar um destino. A constante `VAZIA` é uma instrução `NOP` compartilhada pelas posições vazias. [Main.java, linhas 87–125](Main.java#L87)

| Método | Linhas | Como interpretar o código |
|---|---|---|
| `Instrucao(Operacao op, int argumento, String variavel)` | 96–108 | Guarda os três campos. Em `PUSH 12`, `argumento` é o literal 12. Em `JMP 12`, o montador grava em `argumento` o índice 3, correspondente ao endereço 12. Em `STORE x`, o nome fica em `variavel`. |
| `Instrucao.inteiro(String texto)` | 110–116 | `Integer.parseInt` converte o texto em inteiro de 32 bits com sinal. Um literal fora do intervalo ou um valor de entrada malformado gera `invalid integer` seguido do texto recebido. |
| `Instrucao.indiceDoEndereco(int endereco, int tamanho)` | 118–124 | Divide o endereço em bytes por `BYTES`, que vale 4 na linha 96. Rejeita endereços negativos, desalinhados e índices maiores que o tamanho do programa. A comparação estrita `indice > tamanho` permite saltar exatamente para o fim e encerrar a execução. |

Para uma linha física de número *n*, contando a partir de 1, o índice no vetor é *n − 1* e o endereço em bytes é *4 × (n − 1)*. A quarta linha, por exemplo, tem índice 3 e endereço 12. Preservar as posições de linhas vazias, comentários e rótulos mantém essa conta válida.

## 4. Montagem em duas passagens

Um salto pode citar um rótulo antes que ele apareça no texto. Por isso, `Montador` registra todos os rótulos na primeira passagem e só converte os operandos de salto na segunda. O construtor privado `Montador()` da linha 131 restringe a criação de instâncias. Toda a montagem usa métodos estáticos. [Main.java, linhas 127–210](Main.java#L127)

| Método | Linhas | Como funciona |
|---|---|---|
| `Montador.montar(List<String> linhas)` | 133–156 | Cria o mapa de nome para índice na linha 134. Nas linhas 138–142, o padrão `ROTULO` separa o nome do texto após os dois-pontos. Assim, `dobro: LOAD x` registra o índice e conserva `LOAD x` na mesma posição. As linhas 143–149 reconhecem também `LABEL dobro` e deixam sua posição vazia. As linhas 152–155 criam o vetor com uma instrução por linha e o preenchem usando o mapa completo. |
| `Montador.decodificar(...)` | 159–182 | Uma linha vazia devolve `Instrucao.VAZIA`. A linha 164 separa as palavras e a 167 converte o opcode para maiúsculas com `Locale.ROOT` antes de consultá-lo no enum. As linhas 171–175 verificam a quantidade de operandos. As linhas 176–181 constroem a instrução com um literal, um nome de variável, um índice de salto ou apenas o opcode. |
| `Montador.registrar(...)` | 184–191 | Rejeita nomes inteiramente numéricos, que teriam a mesma grafia de um endereço. Na linha 188, `putIfAbsent` registra o par nome–índice ou permite identificar um rótulo já definido. |
| `Montador.destino(...)` | 193–202 | Para um operando numérico, a linha 195 converte o endereço em bytes para índice. Para um nome, as linhas 197–201 consultam o mapa. Um nome ausente gera `unknown label`. Os nomes de rótulos são consultados com a grafia original. |
| `Montador.conferirOperandos(...)` | 204–209 | A linha 205 soma 1 à quantidade esperada porque `partes[0]` contém o próprio opcode. Por exemplo, `PUSH` exige duas palavras e `ADD` exige uma. O erro indica a linha do arquivo usando `indice + 1`. |

`LABEL` é uma diretiva do montador. Quando aparece sozinha com o nome do rótulo, sua posição chega à máquina virtual como `NOP`. Já na forma `dobro: LOAD x`, a mesma posição contém a operação `LOAD`.

## 5. Otimização de saltos

Se um `JZ ponte` leva a um rótulo cuja primeira instrução é `JMP fim`, o otimizador pode fazer o próprio `JZ` saltar diretamente para `fim`. A condição continua sendo consumida uma vez. A execução economiza um `JMP` sempre que percorre esse caminho. [Main.java, linhas 212–251](Main.java#L212)

O construtor privado `Otimizador()`, na linha 213, segue a mesma organização do montador. O método estático `Otimizador.otimizar(Instrucao[] programa)` tem duas passagens.

1. **Linhas 218–232.** O vetor `destinos` reserva uma posição adicional que representa o fim do programa. A varredura começa no último índice. Para `NOP`, copia o destino já calculado da posição seguinte. Para `JMP`, copia o alvo gravado na instrução. Para qualquer outra operação, mantém o índice atual. Assim, cada consulta pode atravessar uma sequência de `NOP` e até um salto incondicional intermediário.
2. **Linhas 234–249.** Para cada `JMP`, `JZ`, `JNZ` e `CALL`, a linha 241 consulta o destino calculado na primeira passagem. Se ele mudou, a linha 243 cria uma instrução com o mesmo opcode e o novo alvo. Todas as posições do programa continuam disponíveis para saltos numéricos e endereços de retorno.

As duas passagens levam tempo O(n) e o vetor auxiliar ocupa espaço O(n), sendo *n* o número de linhas de código. Há cinco programas com as contagens de saltos antes e depois em [exemplos/otimizacao.md](exemplos/otimizacao.md).

## 6. Execução na máquina virtual

As linhas 254–257 definem o estado da máquina. O vetor `pilha` comporta 65.536 inteiros. O campo `altura` conta quantas posições estão ocupadas, e o topo fica em `pilha[altura - 1]` quando há elementos. O mapa `memoria` associa cada nome de variável ao último inteiro guardado por `STORE`. Todas as chamadas de função da mesma execução compartilham essa pilha e esse mapa. [Main.java, linhas 253–306](Main.java#L253)

### O laço de `MaquinaVirtual.executar(...)`

O contador de programa `pc` começa no índice 0. Na linha 262, **`programa[pc++]` busca a instrução no índice atual e, em seguida, incrementa o contador**. Durante o `switch`, `pc` já aponta para a próxima instrução sequencial. Um salto substitui esse valor. Ao atingir `programa.length`, a condição da linha 261 encerra o laço.

| Linhas | Opcode | Efeito durante a execução |
|---|---|---|
| 264–265 | `NOP`, `HALT` | `NOP` deixa o laço avançar normalmente. `HALT` retorna de `executar` imediatamente. |
| 266–268 | `PUSH`, `POP`, operações binárias | `PUSH` acrescenta o argumento à pilha. `POP` remove e descarta o topo. Aritmética binária e comparações são delegadas a `operar`. |
| 269–272 | `NEG` | Exige um elemento e troca o sinal do topo na própria posição, preservando a altura. |
| 273–280 | `STORE`, `LOAD` | `STORE` desempilha e guarda o valor na variável, sobrescrevendo um valor anterior. `LOAD` consulta o mapa e empilha o inteiro guardado. Uma variável ausente gera `undefined variable`. |
| 281–291 | `JMP`, `JZ`, `JNZ` | `JMP` atribui o destino a `pc`. `JZ` faz isso quando o topo vale zero e `JNZ` quando é diferente de zero. Como `desempilhar()` faz parte da avaliação da condição, ambos removem o topo mesmo quando o fluxo segue para a linha seguinte. |
| 292–297 | `CALL`, `RET` | `CALL` empilha `pc * Instrucao.BYTES`, o endereço em bytes da próxima instrução, e salta. `RET` desempilha um inteiro, valida o endereço e o converte em índice. Antes de um `RET`, a função precisa deixar o endereço de retorno no topo. |
| 298–303 | `READ`, `PRINT` | `READ` lê um inteiro e o empilha. `PRINT` consulta o topo e passa seu texto ao método de saída, preservando o valor na pilha. Com altura zero, segue a execução sem imprimir. |

### Aritmética, comparação e acesso à pilha

| Método | Linhas | Por que estas linhas importam |
|---|---|---|
| `MaquinaVirtual.operar(Operacao op)` | 308–330 | Exige dois valores. As linhas 310–311 leem `a` no penúltimo lugar e `b` no topo. Essa ordem define `a - b`, `a / b` e as comparações. As linhas 312–314 detectam divisor zero em `DIV` e `MOD`. A linha 315 grava o resultado sobre `a` e a 329 reduz a altura em um. Por exemplo, `[9, 2]` vira `[7]` com `SUB`. |
| `MaquinaVirtual.exigir(int quantidade)` | 332–336 | Compara a altura com o mínimo exigido. Havendo menos elementos, lança `stack underflow` antes de acessar uma posição inválida. |
| `MaquinaVirtual.desempilhar()` | 338–341 | Verifica que existe um elemento. Em `pilha[--altura]`, a altura diminui primeiro, e o novo índice identifica o antigo topo. |
| `MaquinaVirtual.empilhar(int valor)` | 343–348 | A linha 344 verifica se a pilha está cheia e sinaliza `stack overflow`. Em `pilha[altura++] = valor`, o índice usado é a primeira posição livre e a altura aumenta em um. |

Nas linhas 316–320, `ADD`, `SUB`, `MUL`, `DIV` e `MOD` usam a aritmética de `int` do Java. A divisão inteira trunca em direção a zero. Por exemplo, −7 dividido por 3 dá −2, com resto −1. Um resultado que ultrapassa 32 bits conserva os 32 bits inferiores, então 2.147.483.647 mais 1 produz −2.147.483.648. Nas linhas 321–326, `EQ`, `NEQ`, `LT`, `GT`, `LE` e `GE` avaliam, respectivamente, igualdade, diferença, menor, maior, menor ou igual e maior ou igual, gravando 1 para verdadeiro e 0 para falso. O `AssertionError` da linha 327 indica uma falha interna caso o interpretador encaminhe a esse método um opcode inesperado. [Main.java, linhas 308–348](Main.java#L308)

## 7. Exemplo completo de chamada e retorno

Este programa guarda 7 em `x`, chama uma função que dobra a variável e imprime o resultado após retornar.

```text
PUSH 7
STORE x
CALL dobro
LOAD x
PRINT
HALT
dobro: LOAD x
PUSH 2
MUL
STORE x
RET
```

Na tabela, `pc` é o índice da instrução no vetor, começando em 0. A pilha é mostrada depois de cada instrução, da base à esquerda para o topo à direita.

| `pc` | Instrução | Pilha depois | `x` depois | Próximo índice ou efeito |
|---:|---|---|---:|---|
| 0 | `PUSH 7` | `[7]` | — | 1 |
| 1 | `STORE x` | `[]` | 7 | 2 |
| 2 | `CALL dobro` | `[12]` | 7 | 6. Guarda o retorno para o índice 3 como 3 × 4 = 12 bytes. |
| 6 | `LOAD x` | `[12, 7]` | 7 | 7 |
| 7 | `PUSH 2` | `[12, 7, 2]` | 7 | 8 |
| 8 | `MUL` | `[12, 14]` | 7 | 9 |
| 9 | `STORE x` | `[12]` | 14 | 10. O endereço de retorno volta ao topo. |
| 10 | `RET` | `[]` | 14 | 3. Converte 12 bytes em índice 3. |
| 3 | `LOAD x` | `[14]` | 14 | 4 |
| 4 | `PRINT` | `[14]` | 14 | 5. Escreve `14` na saída padrão. |
| 5 | `HALT` | `[14]` | 14 | Encerra a execução. |
