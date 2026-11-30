package falcon;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

final class EmbeddedScriptTest {
    static int run() throws Exception {
        Path archive = Files.createTempFile("falcon-mod-", ".jar");
        Files.delete(archive);
        try (var jar = FileSystems.newFileSystem(URI.create("jar:" + archive.toUri()), Map.of("create", "true"))) {
            Path folder = jar.getPath("/falcon");
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("helper.fc"), "func greeting() -> string { give \"hello fabric\" }");
            Path entry = folder.resolve("main.fc");
            Files.writeString(entry, "use \"helper.fc\" as helper\nuse os\nfunc init() { say(helper.greeting(), os.args()[0]) }");
            var bytes = new ByteArrayOutputStream();
            EmbeddedScript.run(entry, "init", List.of("test-mod"), new PrintStream(bytes, true, StandardCharsets.UTF_8), 1000);
            if (!bytes.toString(StandardCharsets.UTF_8).trim().equals("hello fabric test-mod"))
                throw new AssertionError("Embedded JAR entrypoint/import/context failed: " + bytes);
            Files.createDirectories(jar.getPath("/stdlib"));
            Files.writeString(jar.getPath("/stdlib/os.fc"), "func args() -> list { give [\"jar-mod\"] }");
            bytes.reset();
            EmbeddedScript.run(entry, "init", List.of("ignored"), new PrintStream(bytes), 1000);
            if (!bytes.toString(StandardCharsets.UTF_8).trim().equals("hello fabric jar-mod"))
                throw new AssertionError("JAR-local standard library was not used: " + bytes);
            try {
                EmbeddedScript.run(entry, "missing", List.of(), System.out, 1000);
                throw new AssertionError("Missing embedded function was accepted");
            } catch (IllegalArgumentException expected) {
                if (!expected.getMessage().contains("func missing()")) throw expected;
            }
            Files.writeString(entry, "func init() { while (true) {} }");
            try {
                EmbeddedScript.run(entry, "init", List.of(), System.out, 100);
                throw new AssertionError("Unbounded embedded loop was accepted");
            } catch (IllegalArgumentException expected) {
                if (!expected.getMessage().contains("step limit")) throw expected;
            }
        } finally { Files.deleteIfExists(archive); }
        return 4;
    }
}
