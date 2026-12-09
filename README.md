###
# OBS: Com auxílio de IA, apenas documenta o TP
###

# Interpretador bytecode em Java

Máquina virtual de pilha do Trabalho Prático 1 de Compiladores. Lê instruções de bytecode em UTF-8 e escreve os resultados na saída padrão. Todo o interpretador está em [Main.java](Main.java) e usa apenas a biblioteca padrão do Java.

## Compilação e execução

Na raiz do repositório, use um JDK 8 ou superior com `javac` e `java` no terminal. Se a pasta `build` ainda não existir, crie-a com `mkdir build`. Os comandos abaixo compilam o interpretador e executam um exemplo que imprime `10`.

```sh
javac -encoding UTF-8 -d build Main.java
java -cp build Main exemplos/functions.bc
```

No Windows, `.\compilar.cmd` compila o interpretador em `build/`. Essa pasta é ignorada pelo Git. Recompile após editar os arquivos Java.

```text
java -cp build Main [--optimize] [--stats] [--stack-size N] [arquivo|-]
```

- Com um arquivo, a VM lê o bytecode dele e reserva a entrada padrão para `READ`.
- Sem arquivo, ou com `-`, o bytecode vem da entrada padrão. No Bash ou no CMD, use `java -cp build Main < programa.bc`. No PowerShell, use `cmd /c "java -cp build Main < programa.bc"`.
- `--stack-size N` define quantos inteiros cabem na pilha. O padrão do projeto é 1.024. `--optimize` ativa a otimização de constantes, `--stats` escreve os contadores em `stderr` e `--help` exibe a ajuda.

## Instruções implementadas

Por exemplo, este programa guarda `8` em `x` e depois o imprime.

```text
PUSH 3
PUSH 5
ADD
STORE x
LOAD x
PRINT
HALT
```

A pilha usa inteiros de 32 bits, com o mesmo overflow de `int` em Java. Operações binárias retiram primeiro `b` (topo), depois `a`, e empilham o resultado.

| Instruções | Efeito |
| --- | --- |
| `PUSH valor`, `POP`, `NEG` | Empilham um inteiro, descartam o topo ou trocam seu sinal, respectivamente. |
| `ADD`, `SUB`, `MUL`, `DIV`, `MOD` | Calculam `a + b`, `a - b`, `a * b`, `a / b` e `a % b`. A divisão inteira trunca em direção a zero. |
| `EQ`, `NEQ`, `LT`, `GT`, `LE`, `GE` | Testam, na ordem, `a == b`, `a != b`, `a < b`, `a > b`, `a <= b` e `a >= b`. Empilham 1 para verdadeiro e 0 para falso. |
| `STORE nome`, `LOAD nome` | `STORE` desempilha e salva na variável global. `LOAD` empilha o valor salvo. |
| `LABEL nome` ou `nome:` | Define um destino para saltos e chamadas. |
| `JMP destino`, `JZ destino`, `JNZ destino` | `JMP` sempre salta. `JZ` salta se o topo for zero e `JNZ` se for diferente de zero. Ambos consomem a condição, mesmo quando seguem para a próxima linha. |
| `CALL destino`, `RET` | `CALL` empilha o endereço da próxima linha e salta. `RET` desempilha esse endereço e retorna. A função deve retirar os temporários antes do retorno e pode guardar o resultado em uma variável. |
| `READ`, `PRINT` | `READ` lê e empilha um inteiro. `PRINT` exibe o topo sem removê-lo. Com a pilha vazia, a execução segue sem imprimir. |
| `HALT` | Encerra a execução. Chegar ao fim do código também encerra o programa. |

### Endereços e rótulos

Cada linha física ocupa quatro bytes, inclusive linhas vazias, rótulos e comentários. O endereço é `4 × (número da linha − 1)`. Pela convenção do exemplo do enunciado, `CALL 12` chama a linha 4 e `CALL 52` chama a linha 14. Os números à esquerda das listagens do PDF ficam fora do bytecode. O caractere `#` inicia um comentário até o fim da linha. Um rótulo pode aparecer antes ou depois do salto que o utiliza. [Exemplo com endereços numéricos](exemplos/numeric-addresses.bc)

Ao carregar o programa, `adicionarLinha` registra os rótulos e cria uma `Instrucao` por linha. Na execução, `pc` guarda o índice da próxima linha e `destino` resolve o alvo quando ocorre um salto ou uma chamada. [Exemplo de laço](exemplos/countdown.bc)

### Entrada para READ

Quando bytecode e dados de `READ` vêm da mesma entrada, uma linha com `---` ou a primeira linha composta só por inteiros inicia os dados. A VM lê os valores em ordem, separados por espaços ou quebras de linha. Ao digitar tudo no terminal, encerre a entrada com EOF. Funções podem aparecer após `HALT`, pois o código é carregado antes da execução. No exemplo de leitura, os dados `3 7` produzem `10`. [Exemplo com READ](exemplos/read.bc)

`PRINT` separa os resultados por quebras de linha, sem quebra extra no final. Erros interrompem a execução e aparecem em `stdout` com o prefixo `# error:`. Os casos incluem `div by zero` (`DIV` ou `MOD` com divisor zero), `stack overflow` e `stack underflow`.

======================================================================================================

# Otimização opcional

Com `--optimize`, a VM pré-calcula dois `PUSH` consecutivos seguidos de aritmética binária ou comparação. O bloco executa em um único passo quando ambos os valores caberiam na pilha original. Os endereços continuam válidos, inclusive para saltos ao meio do bloco. Divisões e restos por zero são tratados quando a instrução é executada.

Nos cinco exemplos, a contagem cai de **5 para 3 despachos da VM**, com as mesmas saídas nos dois modos. O pré-cálculo ocorre durante o carregamento.

| Programa | Expressão | Saída |
| --- | --- | --- |
| [Soma](exemplos/otimizacoes/01-add.bc) | `3 + 5` | 8 |
| [Subtração](exemplos/otimizacoes/02-sub.bc) | `20 - 7` | 13 |
| [Multiplicação](exemplos/otimizacoes/03-mult.bc) | `6 * 7` | 42 |
| [Divisão](exemplos/otimizacoes/04-div.bc) | `17 / 3` | 5 |
| [Comparação](exemplos/otimizacoes/05-comp.bc) | `4 < 9` | 1 |

```sh
java -cp build Main --stats exemplos/otimizacoes/01-add.bc
java -cp build Main --optimize --stats exemplos/otimizacoes/01-add.bc
```

`instructions` conta as operações executadas, excluindo linhas vazias, comentários e rótulos isolados. `optimized blocks` conta quantas vezes um bloco pré-calculado foi executado.

<details>
<summary>Histórico da versão inicial — otimização de saltos e cinco exemplos</summary>

Na versão inicial, os desvios eram otimizados da seguinte forma.

Quando o destino de `JMP`, `JZ`, `JNZ` ou `CALL` começa com um `JMP`, o interpretador redireciona o desvio para o destino desse `JMP`. Rótulos isolados e linhas vazias podem ser atravessados nessa busca. O código conserva a numeração dos endereços. `CALL` continua empilhando o endereço da instrução seguinte e os desvios condicionais continuam consumindo o topo da pilha.

O otimizador percorre o programa duas vezes antes da execução. O primeiro percurso calcula os destinos que permitem pular até um `JMP` intermediário. O segundo atualiza os operandos de desvio. O custo é linear no número de linhas, inclusive quando o programa contém saltos cíclicos.

Cada bloco abaixo é um programa completo. A contagem considera apenas instruções `JMP` executadas.

#### 1. Dois saltos consecutivos

```text
JMP ponte
ponte:
JMP fim
fim:
PUSH 42
PRINT
HALT
```

O primeiro salto passa a ir diretamente a `fim`. A contagem cai de dois `JMP` para um. A saída é `42`.

#### 2. Condição igual a zero

```text
PUSH 0
JZ caso_zero
PUSH 99
PRINT
HALT
caso_zero:
JMP exibir
exibir:
PUSH 0
PRINT
HALT
```

`JZ` consome o zero e salta para `exibir`. A contagem cai de um `JMP` para zero. A saída é `0`.

#### 3. Condição diferente de zero

```text
PUSH 7
PUSH -1
JNZ duplicar
HALT
duplicar:
JMP calcular
calcular:
PUSH 2
MUL
PRINT
HALT
```

`JNZ` consome `-1` e deixa `7` na pilha para a multiplicação. O desvio passa a ir para `calcular`. A contagem cai de um `JMP` para zero. A saída é `14`.

#### 4. Chamada por um rótulo intermediário

```text
CALL funcao
LOAD resultado
PRINT
HALT
funcao:
JMP calcular
calcular:
PUSH 6
PUSH 7
MUL
STORE resultado
RET
```

`CALL` passa a entrar em `calcular`. Depois que `STORE` retira o produto da pilha, `RET` encontra o endereço de `LOAD resultado`. A contagem cai de um `JMP` para zero. A saída é `42`.

#### 5. Desvio repetido em um laço

```text
PUSH 3
STORE n
inicio:
LOAD n
PRINT
POP
LOAD n
PUSH 1
SUB
STORE n
LOAD n
JNZ repetir
HALT
repetir:
JMP inicio
```

`JNZ` volta diretamente a `inicio` quando `n` vale `2` ou `1`. Ao chegar a zero, o laço termina em `HALT`. A contagem cai de dois `JMP` para zero. A saída permanece `3`, `2` e `1`, um valor por linha.

</details>