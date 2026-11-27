# Interpretador de bytecode em Java

Máquina virtual de pilha para o trabalho de Compiladores. Lê bytecode em UTF-8 pela entrada padrão e escreve os resultados de `PRINT` na saída padrão.

## Compilar e executar

Na raiz do repositório, com um JDK 17 ou superior, execute

```sh
make
java -cp build Main < programa.bc
```

O comando `make` compila o interpretador com `javac --release 17 -encoding UTF-8 -d build Main.java`. O diretório `build/` contém os arquivos `.class` gerados.

Para experimentar a instrução `READ`, execute

```sh
java -cp build Main <<'FIM'
READ
PUSH 2
MUL
PRINT
HALT
21
FIM
```

A saída é `42`. Como o bytecode e os dados compartilham a entrada padrão, a primeira linha que começa com um inteiro isolado ou seguido de espaço inicia os dados. Cada `READ` consome o próximo inteiro, mesmo quando há vários na mesma linha. Os dados devem vir depois de todo o código, inclusive das funções.

## Semântica da máquina

- A pilha comporta 65.536 inteiros de 32 bits com sinal. Os resultados aritméticos seguem o comportamento de `int` em Java. Por exemplo, somar 1 a 2.147.483.647 produz −2.147.483.648.
- `STORE` retira o topo e guarda o valor na variável. `LOAD` empilha o valor guardado. `PRINT` exibe o topo e o preserva. Com a pilha vazia, `PRINT` segue para a instrução seguinte sem emitir saída.
- `JZ` e `JNZ` consomem a condição tanto no salto quanto na continuação sequencial. `CALL` empilha o endereço de retorno na mesma pilha dos dados, e `RET` retira esse endereço.
- A primeira linha do bytecode tem endereço 0. Cada linha ocupa quatro bytes, inclusive linhas vazias, comentários e rótulos. Assim, `JMP 12` vai para a quarta linha. Também é possível usar nomes, declarados como `LABEL nome` ou `nome:`. O caractere `#` inicia um comentário.
- A execução termina em `HALT`, ao alcançar o fim do código ou no primeiro erro. Os erros de execução seguem o formato dos arquivos de teste, como `# error: stack underflow`.

O montador resolve rótulos antes da execução. Em seguida, o otimizador encurta os saltos que passam por um desvio intermediário. Os cinco exemplos mostram o bytecode, a saída e quantos saltos deixam de ser executados. [Exemplos de otimização](exemplos/otimizacao.md)
