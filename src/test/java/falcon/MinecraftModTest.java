package falcon;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

final class MinecraftModTest {
    static int run() throws Exception {
        Path project = Files.createTempDirectory("falcon-mod-test-");
        var bytes = new ByteArrayOutputStream(); var out = new PrintStream(bytes);
        try {
            if (MinecraftModCommand.run(new String[]{"minecraft", "init", project.toString()}, out, out) != 0)
                throw new AssertionError(bytes.toString());
            Files.createDirectories(project.resolve("falcon/modules/helper"));
            Files.writeString(project.resolve("falcon/modules/helper/module.json"), "{\"name\":\"helper\",\"main\":\"entry.fc\"}");
            Files.writeString(project.resolve("falcon/modules/helper/entry.fc"), "func answer() -> int { give 42 }");
            Files.writeString(project.resolve("falcon/main.fc"), "use helper\nfunc onInitialize() { say(helper.answer()) }");
            Files.writeString(project.resolve(".env"), "not for distribution");
            Files.writeString(project.resolve("falcon/private.key"), "not for distribution");
            Path jar = MinecraftModCommand.build(project, null, out);
            try (JarFile archive = new JarFile(jar.toFile())) {
                if (archive.getEntry("fabric.mod.json") == null || archive.getEntry("falcon/main.fc") == null || archive.getEntry("falcon/modules/helper/module.json") == null
                        || archive.getEntry(".env") != null || archive.getEntry("falcon/private.key") != null)
                    throw new AssertionError("Mod bundle contents are wrong");
            }
            try (var archive = java.nio.file.FileSystems.newFileSystem(jar)) {
                var execution = new ByteArrayOutputStream();
                EmbeddedScript.run(archive.getPath("/falcon/main.fc"), "onInitialize", java.util.List.of(), new PrintStream(execution), 1000);
                if (!execution.toString().trim().equals("42")) throw new AssertionError("Packaged custom-main module failed");
            }
            byte[] original = Files.readAllBytes(jar);
            Files.writeString(project.resolve("falcon/main.fc"), "func onInitialize() { missing() }");
            try { MinecraftModCommand.build(project, null, out); throw new AssertionError("Bad source packaged"); }
            catch (java.io.IOException expected) {
                if (!expected.getMessage().contains("Unknown function")) throw expected;
            }
            if (!java.util.Arrays.equals(original, Files.readAllBytes(jar))) throw new AssertionError("Failed build replaced good JAR");
            Files.writeString(project.resolve("falcon/main.fc"), "func other() {}");
            try { MinecraftModCommand.build(project, null, out); throw new AssertionError("Missing entry accepted"); }
            catch (java.io.IOException expected) {
                if (!expected.getMessage().contains("Entry function")) throw expected;
            }
            if (MinecraftModCommand.run(new String[]{"minecraft", "init", project.toString()}, out, out) == 0)
                throw new AssertionError("Init overwrote an existing project");
            return 6;
        } finally {
            try (var files = Files.walk(project)) {
                for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }
}
