# Otimização de saltos

Quando o destino de `JMP`, `JZ`, `JNZ` ou `CALL` começa com um `JMP`, o interpretador redireciona o desvio para o destino desse `JMP`. Rótulos isolados e linhas vazias podem ser atravessados nessa busca. O código conserva a numeração dos endereços. `CALL` continua empilhando o endereço da instrução seguinte e os desvios condicionais continuam consumindo o topo da pilha.

O otimizador percorre o programa duas vezes antes da execução. O primeiro percurso calcula os destinos que permitem pular até um `JMP` intermediário. O segundo atualiza os operandos de desvio. O custo é linear no número de linhas, inclusive quando o programa contém saltos cíclicos.

Cada bloco abaixo é um programa completo. A contagem considera apenas instruções `JMP` executadas.

## 1. Dois saltos consecutivos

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

## 2. Condição igual a zero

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

## 3. Condição diferente de zero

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

## 4. Chamada por um rótulo intermediário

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

## 5. Desvio repetido em um laço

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
