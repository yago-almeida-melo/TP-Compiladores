# Interpretador bytecode em Java

Implementação do Trabalho Prático 1 de Compiladores: uma máquina virtual de pilha que lê bytecode textual em UTF-8 e escreve o resultado da execução na saída padrão. O projeto usa apenas a biblioteca padrão do Java e inclui a otimização opcional proposta no enunciado.

O programa recebe diretamente instruções como `PUSH`, `ADD` e `PRINT`. Não é necessário traduzir uma linguagem de alto nível para bytecode.

Todo o interpretador está em `Main.java`, que pode ser compilado isoladamente. Os exemplos, a documentação e os testes são arquivos de apoio.

## Compilação e execução

Requisito: JDK 8 ou superior, com `java` e `javac` disponíveis no terminal. Execute os comandos na raiz do repositório:

No Windows, o script [compilar.cmd](compilar.cmd) compila o interpretador e os testes, colocando todos os arquivos `.class` em `build/`:

```powershell
.\compilar.cmd
java -cp build Main
```

Para compilar manualmente, em qualquer plataforma:

```text
javac -encoding UTF-8 -d build Main.java
java -cp build Main
```

A opção `-d build` define a pasta dos arquivos compilados; `-cp build` indica onde o Java deve procurar as classes para executar. Mantenha `-d build` também nas compilações manuais.

A organização dos arquivos fica assim:

```text
Main.java                  código-fonte do interpretador
compilar.cmd               script de compilação para Windows
tests/InterpreterTest.java código-fonte dos testes
build/                     arquivos .class gerados
```

`build/` e arquivos `.class` são ignorados pelo Git. Execute novamente a compilação após alterar um arquivo `.java`.

Sem argumento de arquivo, o programa lê o bytecode da entrada padrão. Por exemplo, para executar um arquivo chamado `programa.bc` no Bash ou no Prompt de Comando do Windows:

```sh
java -cp build Main < programa.bc
```

No PowerShell, é possível usar o redirecionamento do Prompt de Comando, preservando os bytes UTF-8 do arquivo:

```powershell
cmd /c "java -cp build Main < programa.bc"
```

Também é possível passar o caminho do arquivo diretamente:

```text
java -cp build Main programa.bc
```

Nesse modo, a entrada padrão fica disponível para os valores consumidos por `READ`.

As opções podem ser combinadas:

```text
java -cp build Main [--optimize] [--stats] [--stack-size N] [arquivo]
```

| Opção | Efeito |
| --- | --- |
| `--optimize` | Ativa a otimização de operações com dois valores constantes. |
| `--stats` | Escreve estatísticas de execução na saída de erro padrão (`stderr`). |
| `--stack-size N` | Define a capacidade da pilha, em quantidade de inteiros. O padrão é 1.024. |
| `arquivo` | Lê o bytecode desse arquivo UTF-8; sem ele, lê o bytecode da entrada padrão. |

## Exemplo básico

Salve o seguinte conteúdo em `programa.bc`:

```text
PUSH 3
PUSH 5
ADD
STORE x
LOAD x
PRINT
HALT
```

A execução produz `8`. Outros programas estão disponíveis em `examples/`:

| Arquivo | Conteúdo |
| --- | --- |
| `variables.bc` | Operações aritméticas e armazenamento de variáveis. |
| `countdown.bc` | Repetição com comparação e saltos por rótulo. |
| `functions.bc` | Chamada e retorno de função. |
| `numeric-addresses.bc` | Exemplo do PDF com `CALL 12` e `CALL 52`. |
| `read.bc` | Leitura de dados com `READ`. |

Por exemplo: `java -cp build Main examples/functions.bc`. A pasta `examples/optimization/` contém cinco casos distintos para observar a otimização.

## Instruções implementadas

A pilha armazena inteiros de 32 bits. Nas operações binárias abaixo, `b` é o topo e `a` é o valor imediatamente abaixo dele. Os dois são retirados e o resultado é empilhado.

| Instrução | Comportamento |
| --- | --- |
| `PUSH valor` | Empilha um inteiro. |
| `POP` | Remove o topo. |
| `ADD`, `SUB`, `MUL` | Calculam, respectivamente, `a + b`, `a - b` e `a * b`. |
| `DIV`, `MOD` | Calculam `a / b` e `a % b`, respectivamente. |
| `NEG` | Substitui o topo pelo seu negativo. |
| `STORE nome` | Retira o topo e salva seu valor na variável. |
| `LOAD nome` | Empilha o valor da variável. |
| `EQ`, `NEQ` | Empilham 1 se `a == b` ou `a != b`, respectivamente; caso contrário, 0. |
| `LT`, `GT`, `LE`, `GE` | Comparam `a` com `b` usando `<`, `>`, `<=` e `>=`, respectivamente, e empilham 0 ou 1. |
| `JMP destino` | Salta incondicionalmente para um endereço ou rótulo. |
| `JZ destino` | Retira a condição do topo e salta se ela for zero. |
| `JNZ destino` | Retira a condição do topo e salta se ela for diferente de zero. |
| `CALL destino` | Empilha o endereço de retorno e salta para a função. |
| `RET` | Retira o endereço do topo e retorna para ele. |
| `READ` | Lê um inteiro da entrada de dados e o empilha. |
| `PRINT` | Imprime o topo sem removê-lo; se a pilha estiver vazia, não produz saída. |
| `HALT` | Encerra a execução. |
| `LABEL nome` ou `nome:` | Define um rótulo para saltos e chamadas. |

As variáveis ficam em um mapa compartilhado por todo o programa. `CALL` e `RET` usam a mesma pilha das operações aritméticas: o endereço de retorno também ocupa uma posição. Por isso, a função deve remover ou armazenar seus resultados temporários antes de executar `RET`. Para devolver um resultado sem retirar o endereço de retorno do topo, pode-se usar uma variável, como `r`, conforme o exemplo do enunciado.

Linhas vazias, rótulos e comentários iniciados por `#` não alteram o estado da máquina. Comentários também podem aparecer depois de uma instrução. Alcançar o fim do código encerra a execução normalmente, mesmo sem `HALT`.

## Endereços e rótulos

Os rótulos são resolvidos antes da execução, permitindo saltos para posições anteriores ou posteriores. Por exemplo:

```text
PUSH 0
JZ fim
PUSH 99
PRINT
fim:
HALT
```

Para destinos numéricos, cada linha física do código ocupa um endereço de quatro bytes, começando em zero:

```text
endereço = 4 × (número da linha − 1)
```

Linhas vazias, rótulos e linhas só de comentário mantêm suas posições, embora não alterem o estado da máquina. Assim, a quarta linha tem endereço 12 e a décima quarta tem endereço 52. Acrescentar uma linha antes de um destino altera seu endereço numérico; rótulos evitam a necessidade de recalcular esses valores.

Essa regra é uma interpretação dos exemplos: na página 4 do PDF, `CALL 12` aponta para o rótulo da linha 4 e `CALL 52` para o rótulo da linha 14. O enunciado não define explicitamente a unidade dos endereços. Os números impressos à esquerda das listagens do PDF são numeração de apresentação e não devem ser incluídos no arquivo de bytecode.

## Entrada para READ

O enunciado define que tanto o bytecode quanto `READ` usam a entrada padrão, mas não especifica como separar código e dados no mesmo fluxo. O interpretador oferece duas convenções para isso.

Quando todo o conteúdo vem da entrada padrão, uma linha contendo apenas `---` separa o programa dos dados:

```text
READ
STORE a
READ
LOAD a
ADD
PRINT
HALT
---
3 7
```

Esse exemplo imprime `10`. Também é aceita a primeira linha composta somente por inteiros como início dos dados, sem o separador:

```text
READ
PRINT
HALT
42
```

Os valores são consumidos na ordem em que aparecem, separados por espaços ou quebras de linha. O código é carregado antes de começar a execução; ao informar tudo manualmente pela entrada padrão, é necessário encerrar esse fluxo com EOF.

Para uso interativo, salve apenas o bytecode em um arquivo e execute:

```text
java -cp build Main programa.bc
```

Os valores de `READ` podem então ser digitados no terminal ou fornecidos por redirecionamento. O primeiro `HALT` não delimita o fim do código durante o carregamento: funções podem estar definidas depois dele.

## Convenções e erros

As decisões abaixo esclarecem pontos não completamente definidos pelo enunciado:

- A capacidade padrão da pilha é de 1.024 inteiros, ajustável por `--stack-size`. O PDF pede uma pilha limitada, mas não determina uma quantidade.
- A aritmética segue `int` do Java, inclusive overflow. Por exemplo, `2147483647 + 1` resulta em `-2147483648`, conforme o teste fornecido. A divisão inteira trunca em direção a zero.
- `PRINT` preserva o topo, como indica a tabela de instruções. Quando vazio, não imprime nem causa erro, comportamento necessário para a saída esperada do terceiro teste fornecido.
- `JZ` e `JNZ` retiram a condição mesmo quando o salto não acontece.
- Endereços numéricos seguem a regra de linhas físicas descrita acima; a separação entre código e dados de `READ` é uma convenção deste programa.

Os resultados de `PRINT` são separados por uma quebra de linha, sem quebra adicional ao final. Mensagens de erro usam o prefixo `# error:` na saída padrão, conforme os arquivos de referência. Entre elas:

```text
# error: div by zero
# error: stack overflow
# error: stack underflow
```

`DIV` e `MOD` com divisor zero produzem o erro de divisão por zero. Erros interrompem a execução. As estatísticas opcionais usam `stderr`, preservando a saída do programa em `stdout`.

## Otimização opcional

Com `--optimize`, o interpretador reconhece sequências consecutivas da forma:

```text
PUSH a
PUSH b
OP
```

`OP` pode ser uma operação aritmética binária ou uma comparação. O resultado entre as constantes é calculado previamente e a sequência pode ser executada em um único despacho da máquina virtual.

A otimização mantém as posições originais das instruções. Saltos para o segundo `PUSH` ou para a operação continuam executando essas instruções normalmente. Portanto, endereços numéricos, rótulos e endereços de retorno não são deslocados. O objetivo é reduzir o número de despachos, sem reescrever o arquivo de entrada.

Antes de usar o bloco otimizado, a máquina verifica se há espaço para os dois valores que a sequência original empilharia. Se não houver, executa as instruções originais, preservando a detecção de overflow. Sequências de `DIV` ou `MOD` com divisor zero não são fundidas, preservando o erro durante a execução. O cálculo das constantes usa a mesma aritmética de 32 bits do interpretador.

Para comparar um exemplo com e sem otimização:

```text
java -cp build Main --stats examples/optimization/01-add.bc
java -cp build Main --optimize --stats examples/optimization/01-add.bc
```

As estatísticas seguem este formato:

```text
instructions: N
optimized blocks: N
```

`instructions` conta os despachos de operações executadas; linhas vazias, rótulos e comentários não entram nessa contagem. Um bloco fundido conta como um despacho.

Os arquivos `01-add.bc`, `02-subtract.bc`, `03-multiply.bc`, `04-divide.bc` e `05-compare.bc`, em `examples/optimization/`, permitem repetir a comparação em programas distintos. Cada um contém duas operações `PUSH`, uma operação binária, `PRINT` e `HALT`: são cinco despachos sem otimização e três quando o bloco é fundido. A saída do programa deve ser igual nos dois modos.

Resultados verificados executando os cinco arquivos nos dois modos:

| Exemplo | Expressão | Saída nos dois modos | Despachos normais | Despachos otimizados |
| --- | --- | --- | --- | --- |
| `01-add.bc` | `3 + 5` | `8` | 5 | 3 |
| `02-subtract.bc` | `20 - 7` | `13` | 5 | 3 |
| `03-multiply.bc` | `6 * 7` | `42` | 5 | 3 |
| `04-divide.bc` | `17 / 3` | `5` | 5 | 3 |
| `05-compare.bc` | `4 < 9` | `1` | 5 | 3 |

A redução medida é de despachos durante a execução. O cálculo prévio das constantes tem custo no carregamento, portanto esses números não representam uma medição de tempo total.

## Organização do código

As classes auxiliares ficam dentro de `Main`, para permitir a entrega de um único arquivo Java:

- `Source` separa o bytecode dos dados de entrada e preserva as linhas físicas.
- `Program` reconhece as instruções e constrói o mapa de rótulos antes da execução. O destino é consultado quando um salto ou chamada acontece.
- `VirtualMachine` mantém o vetor da pilha, sua quantidade de elementos, o mapa de variáveis e o contador de programa `pc`.
- `foldConstants` identifica os blocos que podem ser executados com um resultado pré-calculado.
- `Output` mantém a formatação exata da saída, inclusive quando ocorre um erro.

Internamente, `pc` é o índice da linha; os endereços numéricos do bytecode são convertidos dividindo por quatro. Antes de executar cada instrução, a máquina avança `pc`; saltos substituem esse valor, e `CALL` salva esse próximo endereço na pilha. Em uma operação binária, primeiro é retirado o operando da direita, depois o da esquerda, preservando a ordem de `SUB`, `DIV`, `MOD` e comparações.

## Testes

O executor de testes também usa apenas a biblioteca padrão do Java:

```text
javac -encoding UTF-8 -d build Main.java tests/InterpreterTest.java
java -cp build InterpreterTest
```

Os testes verificam o comportamento do interpretador e a equivalência entre execução normal e otimizada, incluindo condições de erro. Os oito pares de entrada e saída fornecidos com o trabalho servem como referências de compatibilidade.

Validação realizada: **802 verificações aprovadas**, incluindo os oito pares fornecidos em ambos os modos, com comparação exata da saída. O código também foi compilado com `javac --release 8` e executado com o JDK 22 disponível no ambiente.
