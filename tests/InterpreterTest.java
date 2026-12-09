import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class InterpreterTest {
    private static final int SUPPLIED_FIXTURES = 16;
    private static int checks;
    private static int failures;
    private static Path tempDir;

    private InterpreterTest() {
    }

    public static void main(String[] args) throws Exception {
        tempDir = Files.createTempDirectory("interpretador-");
        try {
            suppliedFixtures();
            arithmeticAndComparison();
            stackAndVariables();
            controlFlow();
            functions();
            inputAndParsing();
            optimization();
            if (failures > 0) {
                throw new AssertionError(failures + " de " + checks + " verificacoes falharam.");
            }
            System.out.println("OK: " + checks + " verificacoes (incluindo os " + SUPPLIED_FIXTURES + " pares).");
        } finally {
            Files.deleteIfExists(tempDir.resolve("stdin"));
            Files.deleteIfExists(tempDir.resolve("stdout"));
            Files.deleteIfExists(tempDir.resolve("stderr"));
            Files.deleteIfExists(tempDir);
        }
    }

    private static void suppliedFixtures() throws IOException {
        Path folder = Paths.get("tests", "TESTS");
        for (int i = 1; i <= SUPPLIED_FIXTURES; i++) {
            String source = read(folder.resolve("in" + i));
            String expected = read(folder.resolve("out" + i));
            String lastLine = expected.substring(expected.lastIndexOf('\n') + 1);
            int exitCode = lastLine.startsWith("# error:") ? 1 : 0;
            checkBoth("fixture " + i, source, expected, exitCode);
        }
    }

    private static void arithmeticAndComparison() throws IOException {
        binary("ADD", 3, 5, 8);
        binary("SUB", 3, 5, -2);
        binary("MUL", -7, 6, -42);
        binary("DIV", 8, 3, 2);
        binary("DIV", -8, 3, -2);
        binary("DIV", 8, -3, -2);
        binary("MOD", 8, 3, 2);
        binary("MOD", -8, 3, -2);
        binary("MOD", 8, -3, 2);
        binary("ADD", Integer.MAX_VALUE, 1, Integer.MIN_VALUE);
        binary("SUB", Integer.MIN_VALUE, 1, Integer.MAX_VALUE);
        binary("MUL", Integer.MAX_VALUE, 2, -2);
        binary("DIV", Integer.MIN_VALUE, -1, Integer.MIN_VALUE);
        binary("MOD", Integer.MIN_VALUE, -1, 0);
        checkBoth("negativo", "PUSH 7\nNEG\nPRINT", "-7", 0);
        checkBoth("NEG com overflow", "PUSH -2147483648\nNEG\nPRINT", "-2147483648", 0);
        String[] operators = {"EQ", "NEQ", "LT", "GT", "LE", "GE"};
        int[][] values = {{3, 3}, {-1, 2}, {8, -3}, {Integer.MIN_VALUE, Integer.MAX_VALUE}};
        for (int[] pair : values) {
            int a = pair[0];
            int b = pair[1];
            boolean[] expected = {a == b, a != b, a < b, a > b, a <= b, a >= b};
            for (int i = 0; i < operators.length; i++) {
                binary(operators[i], a, b, expected[i] ? 1 : 0);
            }
        }
        checkBoth("DIV por zero", "PUSH 1\nPUSH 0\nDIV\nPUSH 99\nPRINT",
                "# error: div by zero", 1);
        checkBoth("MOD por zero", "PUSH 1\nPUSH 0\nMOD", "# error: div by zero", 1);
        checkBoth("saida antes do erro", "PUSH 7\nPRINT\nPUSH 0\nDIV\nPRINT",
                "7\n# error: div by zero", 1);
    }

    private static void stackAndVariables() throws IOException {
        checkBoth("PRINT vazio", "PRINT\nPRINT", "", 0);
        checkBoth("PRINT preserva topo", "PUSH 42\nPRINT\nPRINT\nPOP\nPRINT", "42\n42", 0);
        checkBoth("STORE remove e atualiza", "PUSH 1\nSTORE x\nPRINT\nLOAD x\nPRINT\n"
                + "PUSH 2\nSTORE x\nLOAD x\nPRINT", "1\n2", 0);
        checkBoth("variavel UTF-8", "PUSH 9\nSTORE a\u00e7\u00e3o\nLOAD a\u00e7\u00e3o\nPRINT", "9", 0);
        checkBoth("variavel inexistente", "LOAD missing", "# error: undefined variable", 1);
        String[] binaryOperators = {"ADD", "SUB", "MUL", "DIV", "MOD", "EQ", "NEQ", "LT", "GT", "LE", "GE"};
        for (String op : binaryOperators) {
            checkBoth(op + " sem operandos", op, "# error: stack underflow", 1);
            checkBoth(op + " com um operando", "PUSH 1\n" + op, "# error: stack underflow", 1);
        }
        String[] unary = {"POP", "NEG", "STORE x", "JZ 0", "JNZ 0", "RET"};
        for (String instruction : unary) {
            checkBoth(instruction + " vazio", instruction, "# error: stack underflow", 1);
        }
        checkBoth("limite exato da pilha", "PUSH 3\nPUSH 4\nPRINT", "4", 0, "--stack-size", "2");
        checkBoth("overflow ao empilhar", "PUSH 3\nPUSH 4\nPUSH 5\nPRINT",
                "# error: stack overflow", 1, "--stack-size", "2");
        checkBoth("LOAD ocupa pilha", "PUSH 3\nSTORE x\nPUSH 4\nLOAD x",
                "# error: stack overflow", 1, "--stack-size", "1");
        checkBoth("liberacao de espaco", "PUSH 3\nPOP\nPUSH 4\nPRINT", "4", 0, "--stack-size", "1");
    }

    private static void controlFlow() throws IOException {
        checkBoth("programa vazio", "", "", 0);
        checkBoth("EOF sem HALT", "PUSH 7\nPRINT", "7", 0);
        checkBoth("HALT interrompe", "HALT\nPUSH 9\nPRINT", "", 0);
        checkBoth("LABEL e rotulo com dois pontos", "JMP first\nPUSH 99\nLABEL first\n"
                + "PUSH 7\nJMP last\nPUSH 88\nlast:\nPRINT", "7", 0);
        checkBoth("JZ tomado", "PUSH 0\nJZ end\nPUSH 9\nPRINT\nend:\nPRINT", "", 0);
        checkBoth("JZ nao tomado consome", "PUSH 2\nJZ end\nPRINT\nPUSH 4\nPRINT\nend:", "4", 0);
        checkBoth("JNZ tomado e negativo", "PUSH -2\nJNZ end\nPUSH 9\nPRINT\nend:\nPRINT", "", 0);
        checkBoth("JNZ nao tomado consome", "PUSH 0\nJNZ end\nPRINT\nPUSH 4\nPRINT\nend:", "4", 0);
        checkBoth("salto numerico conta linhas fisicas", "JMP 20\nPUSH 999\n\n# comentario\nunused:\nPUSH 42\nPRINT", "42", 0);
        checkBoth("salto ao fim", "JMP 8\nHALT", "", 0);
        checkBoth("salto nao tomado ignora destino numerico invalido", "PUSH 1\nJZ 999\nPUSH 7\nPRINT", "7", 0);
        checkBoth("endereco negativo", "JMP -4", "# error: invalid address", 1);
        checkBoth("endereco desalinhado", "JMP 2", "# error: invalid address", 1);
        checkBoth("endereco alem do codigo", "JMP 100", "# error: invalid address", 1);
        checkBoth("while do enunciado", "PUSH 5\nSTORE x\nLOOP_START:\nLOAD x\nPUSH 0\nGT\n"
                + "JZ LOOP_END\nLOAD x\nPRINT\nLOAD x\nPUSH 1\nSUB\nSTORE x\nJMP LOOP_START\n\nLOOP_END:",
                "5\n4\n3\n2\n1", 0);
    }

    private static void functions() throws IOException {
        checkBoth("CALL na ultima linha retorna ao fim do programa", String.join("\n",
                "JMP inicio", "funcao: PUSH 7", "PRINT", "POP", "RET", "inicio: CALL funcao"), "7", 0);
        String numericExample = "CALL 12 # MAIN_START\nHALT\n\nMAIN_START:\nPUSH 3\nPUSH 4\n"
                + "STORE b\nSTORE a\nCALL 52 # ADD_INICIO\nPUSH 0\nSTORE r\nRET\n\nADD_INICIO:\n"
                + "LOAD a\nLOAD b\nADD\nPRINT\nPOP\nRET";
        checkBoth("funcoes numericas do PDF", numericExample, "7", 0);
        checkBoth("retorno na pilha de dados", "CALL fn\nPRINT\nHALT\nfn:\nPRINT\nRET", "4", 0);
        checkBoth("chamadas aninhadas", "CALL first\nHALT\nfirst:\nCALL second\nRET\nsecond:\n"
                + "PUSH 7\nPRINT\nPOP\nRET", "7", 0);
        checkBoth("CALL usa capacidade da pilha", "PUSH 9\nCALL fn\nHALT\nfn:\nRET",
                "# error: stack overflow", 1, "--stack-size", "1");
        checkBoth("RET valida destino", "PUSH -4\nRET", "# error: invalid address", 1);
        checkBoth("recursao", "PUSH 4\nSTORE n\nCALL recurse\nHALT\nrecurse:\nLOAD n\nJZ done\n"
                + "LOAD n\nPRINT\nPOP\nLOAD n\nPUSH 1\nSUB\nSTORE n\nCALL recurse\ndone:\nRET",
                "4\n3\n2\n1", 0);
        checkBoth("recursao excede pilha", "CALL recurse\nHALT\nrecurse:\nCALL recurse\nRET",
                "# error: stack overflow", 1, "--stack-size", "4");
        checkBoth("funcao retorna em variavel", "PUSH 3\nPUSH 7\nSTORE b\nSTORE a\nCALL FUNC_START\n"
                + "LOAD r\nPRINT\nJMP END\n\nFUNC_START:\nLOAD a\nLOAD b\nADD\nSTORE r\nRET\n\nEND:", "10", 0);
    }

    private static void inputAndParsing() throws IOException {
        checkBoth("READ com comentarios entre dados sem separador", String.join("\n",
                "READ", "READ", "SUB", "PRINT", "HALT", "-3 # primeiro valor", "# intervalo", "+5"), "-8", 0);
        checkBoth("READ com separador", "READ\nSTORE x\nREAD\nLOAD x\nSUB\nPRINT\nHALT\n---\n5\n12", "7", 0);
        checkBoth("READ com sufixo numerico", "READ\nREAD\nADD\nPRINT\nHALT\n-2 44", "42", 0);
        checkBoth("READ com sinal positivo", "READ\nPRINT\n---\n+42", "42", 0);
        checkBoth("READ insuficiente", "READ\nREAD\n---\n42", "# error: invalid input", 1);
        checkBoth("READ invalido", "READ\nPRINT\n---\nabc", "# error: invalid input", 1);
        checkBoth("READ fora de int32", "READ\n---\n2147483648", "# error: invalid input", 1);
        checkBoth("READ ocupa pilha", "PUSH 1\nREAD\n---\n2", "# error: stack overflow", 1, "--stack-size", "1");
        checkBoth("READ antes de funcao apos HALT", "CALL fn\nPRINT\nHALT\nfn:\nREAD\nSTORE x\n"
                + "RET\n---\n23", "", 0);
        checkBoth("UTF-8 BOM, CRLF e comentarios", "\ufeff# inicio\r\n\r\nPUSH 21 # valor\r\nPUSH 2\r\nMUL\r\nPRINT\r\n", "42", 0);
        checkBoth("espacos e tabulacoes", "  PUSH\t+2  \n PUSH 3\t\nADD\nPRINT", "5", 0);
        checkBoth("instrucao desconhecida", "BOGUS", "# error: invalid instruction", 1);
        checkBoth("operando ausente", "PUSH", "# error: invalid instruction", 1);
        checkBoth("operando extra", "POP 1", "# error: invalid instruction", 1);
        checkBoth("PUSH fora de int32", "PUSH 2147483648", "# error: invalid value", 1);
        checkBoth("rotulo duplicado", "LABEL x\nx:", "# error: duplicate label", 1);
        checkBoth("rotulo indefinido", "JMP missing", "# error: undefined label", 1);

        Path temporaryProgram = Files.createTempFile(Paths.get("tests"), "read-program-", ".bc");
        try {
            Files.write(temporaryProgram, "READ\nPUSH 2\nMUL\nPRINT".getBytes(StandardCharsets.UTF_8));
            checkBoth("arquivo e READ em stdin", "21", "42", 0, temporaryProgram.toString());
        } finally {
            Files.deleteIfExists(temporaryProgram);
        }
    }

    private static void optimization() throws IOException {
        String chamadaComSubtracao = String.join("\n",
                "CALL subtrair", "HALT", "subtrair: PUSH 7", "PUSH 8", "SUB", "PRINT", "POP", "RET");
        checkBoth("retorno e dois operandos cabem em tres vagas", chamadaComSubtracao, "-1", 0, "--stack-size", "3");
        checkBoth("retorno ocupa a vaga do segundo PUSH", chamadaComSubtracao, "# error: stack overflow", 1,
                "--stack-size", "2");
        Result cabemOsDois = run(chamadaComSubtracao, "--stack-size", "3", "--optimize", "--stats");
        Result cabeSoUm = run(chamadaComSubtracao, "--stack-size", "2", "--optimize", "--stats");
        assertEquals("bloco otimizado dentro da funcao", "instructions: 6\noptimized blocks: 1",
                normalizeStats(cabemOsDois.error));
        assertEquals("overflow acontece no segundo PUSH", "instructions: 3\noptimized blocks: 0",
                normalizeStats(cabeSoUm.error));
        checkBoth("salto evita divisao por zero em bloco de constantes", String.join("\n",
                "JMP fim", "PUSH 1", "PUSH 0", "DIV", "fim: PUSH 9", "PRINT"), "9", 0);
        checkBoth("salto ao segundo PUSH de bloco", "PUSH 10\nJMP 12\nPUSH 2\nPUSH 3\nADD\nPRINT", "13", 0);
        checkBoth("salto ao operador de bloco", "PUSH 20\nPUSH 7\nJMP 20\nPUSH 2\nPUSH 3\nSUB\nPRINT", "13", 0);
        checkBoth("overflow intermediario impede fusao", "PUSH 2\nPUSH 3\nADD\nPRINT",
                "# error: stack overflow", 1, "--stack-size", "1");
        checkBoth("pilha quase cheia impede fusao", "PUSH 99\nPUSH 2\nPUSH 3\nADD\nPRINT",
                "# error: stack overflow", 1, "--stack-size", "2");
        checkBoth("erro aritmetico preservado", "PUSH 99\nPRINT\nPUSH 2\nPUSH 0\nDIV\nPRINT",
                "99\n# error: div by zero", 1);
        String program = "PUSH 3\nPUSH 5\nADD\nPRINT\nHALT";
        Result regular = run(program, "--stats");
        Result optimized = run(program, "--stats", "--optimize");
        assertEquals("stats nao polui stdout normal", "8", regular.output);
        assertEquals("stats nao polui stdout otimizado", "8", optimized.output);
        assertEquals("stats normal", "instructions: 5\noptimized blocks: 0", normalizeStats(regular.error));
        assertEquals("stats otimizado", "instructions: 3\noptimized blocks: 1", normalizeStats(optimized.error));
    }

    private static void binary(String opcode, int left, int right, int expected) throws IOException {
        checkBoth(opcode + " " + left + " " + right,
                "PUSH " + left + "\nPUSH " + right + "\n" + opcode + "\nPRINT", Integer.toString(expected), 0);
    }

    private static void checkBoth(String name, String input, String output, int exitCode, String... args) throws IOException {
        check(name, input, output, exitCode, args);
        String[] optimizedArgs = Arrays.copyOf(args, args.length + 1);
        optimizedArgs[args.length] = "--optimize";
        check(name + " [otimizado]", input, output, exitCode, optimizedArgs);
    }

    private static void check(String name, String input, String output, int exitCode, String... args) throws IOException {
        Result result = run(input, args);
        assertEquals(name + " stdout", output, result.output);
        assertEquals(name + " codigo de saida", Integer.toString(exitCode), Integer.toString(result.exitCode));
        assertEquals(name + " stderr", "", result.error);
    }

    private static Result run(String input, String... args) throws IOException {
        String executable = File.separatorChar == '\\' ? "java.exe" : "java";
        String java = Paths.get(System.getProperty("java.home"), "bin", executable).toString();
        List<String> command = new ArrayList<>(Arrays.asList(
                java, "-Dfile.encoding=UTF-8", "-cp", System.getProperty("java.class.path"), "Main"));
        command.addAll(Arrays.asList(args));

        Path stdin = tempDir.resolve("stdin");
        Path stdout = tempDir.resolve("stdout");
        Path stderr = tempDir.resolve("stderr");
        Files.write(stdin, input.getBytes(StandardCharsets.UTF_8));
        Process process = new ProcessBuilder(command)
                .redirectInput(stdin.toFile())
                .redirectOutput(stdout.toFile())
                .redirectError(stderr.toFile())
                .start();
        try {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor();
                throw new IOException("O interpretador excedeu 30 segundos.");
            }
        } catch (InterruptedException exception) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Teste interrompido.", exception);
        }
        return new Result(process.exitValue(), read(stdout), read(stderr));
    }

    private static void assertEquals(String name, String expected, String actual) {
        checks++;
        if (!expected.equals(actual)) {
            failures++;
            System.err.println(name + ": esperado " + quote(expected) + ", recebido " + quote(actual));
        }
    }

    private static String normalizeStats(String value) {
        return value.replace("\r\n", "\n").trim();
    }

    private static String quote(String value) {
        return '"' + value.replace("\r", "\\r").replace("\n", "\\n") + '"';
    }

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static final class Result {
        final int exitCode;
        final String output;
        final String error;

        Result(int exitCode, String output, String error) {
            this.exitCode = exitCode;
            this.output = output;
            this.error = error;
        }
    }
}
