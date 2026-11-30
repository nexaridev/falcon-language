package falcon;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Runs checked Falcon entrypoints in the caller's JVM, without CLI side effects. */
public final class EmbeddedScript {
    private EmbeddedScript() {}

    public static void run(Path file, String function, List<String> arguments, PrintStream output,
                           long maxSteps) throws IOException {
        if (maxSteps < 1) throw new IllegalArgumentException("maxSteps must be positive.");
        String source = Files.readString(file);
        ModuleLoader loader = new ModuleLoader();
        try {
            Ast.Program program = loader.load(file, source);
            Checker checker = new Checker();
            checker.check(program, false);
            if (!checker.errors.isEmpty()) throw checker.errors.get(0);
            Ast.Function entry = checker.functions.get(function);
            if (entry == null || !entry.parameters().isEmpty() || entry.result() != Ast.Type.VOID)
                throw new IllegalArgumentException("Falcon entrypoint must be func " + function + "() with no return value.");
            new Interpreter(checker, output, maxSteps, InputStream.nullInputStream(), arguments).runEntry(function);
        } catch (FalconError error) {
            throw new IllegalArgumentException(loader.diagnostic(error, file.toString(), source), error);
        }
    }
}
