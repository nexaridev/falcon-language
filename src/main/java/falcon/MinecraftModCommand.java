package falcon;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/** Source-mod packaging: Fabric loads Falcon entrypoints through the installed language adapter. */
final class MinecraftModCommand {
    private MinecraftModCommand() {}

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length < 2 || !args[0].equals("minecraft")
                || !(args[1].equals("build") || args[1].equals("init"))) {
            err.println("Usage: falcon mod minecraft <init|build> [directory] [--out=<directory>]"); return 2;
        }
        Path directory = Path.of("."); Path output = null; boolean hasDirectory = false;
        for (int i = 2; i < args.length; i++) {
            if (args[i].startsWith("--out=") && !args[i].substring(6).isBlank()) output = Path.of(args[i].substring(6));
            else if (!args[i].startsWith("--") && !hasDirectory) { directory = Path.of(args[i]); hasDirectory = true; }
            else { err.println("Unknown mod option: " + args[i]); return 2; }
        }
        try {
            if (args[1].equals("init")) {
                if (output != null) throw new IOException("--out is a build option.");
                scaffold(directory); out.println("Created Falcon Fabric project: " + directory.toAbsolutePath().normalize());
                out.println("Edit fabric.mod.json and falcon/main.fc, then run falcon mod minecraft build.");
            } else build(directory, output, out);
            return 0;
        } catch (Exception e) { err.println("Falcon mod: " + e.getMessage()); return 1; }
    }

    private static void scaffold(Path directory) throws IOException {
        directory = directory.toAbsolutePath().normalize();
        // Refuse to overwrite any existing project content.
        if (Files.exists(directory)) {
            try (var children = Files.list(directory)) {
                if (children.findAny().isPresent()) throw new IOException("Choose an empty folder for mod init.");
            }
        }
        Files.createDirectories(directory.resolve("falcon/modules"));
        Files.writeString(directory.resolve("fabric.mod.json"), """
                {
                  "schemaVersion": 1, "id": "falcon_example", "version": "0.1.0",
                  "name": "Falcon Example", "environment": "*", "license": "Apache-2.0",
                  "entrypoints": {"main": [{"adapter": "falcon", "value": "falcon/main.fc::onInitialize"}]},
                  "depends": {"fabricloader": ">=0.16.0", "fabric-language-falcon": ">=0.1.0", "minecraft": "1.21.1", "java": ">=21"}
                }
                """);
        Files.writeString(directory.resolve("falcon/main.fc"), """
                use java:org.slf4j.LoggerFactory
                use "native/java.fc" as j
                func onInitialize() {
                    var logger = LoggerFactory.getLogger("falcon_example")
                    j.autoCall(logger, "info", ["Hello from a Falcon Fabric mod!"])
                }
                """);
        Files.writeString(directory.resolve(".gitignore"), "build/\nrun/\n.env\n");
    }

    static Path build(Path project, Path output, PrintStream out) throws IOException {
        Path root = project.toRealPath();
        Object parsed = Json.read(Files.readString(root.resolve("fabric.mod.json")));
        if (!(parsed instanceof Map<?, ?> metadata)) throw new IOException("fabric.mod.json must be an object.");
        String id = string(metadata, "id"), version = string(metadata, "version");
        if (!id.matches("[a-z][a-z0-9_-]{1,63}")) throw new IOException("Invalid Fabric mod id: " + id);
        if (!version.matches("[A-Za-z0-9][A-Za-z0-9._+-]*")) throw new IOException("Invalid mod version.");
        if (!(metadata.get("schemaVersion") instanceof Number schema) || schema.intValue() != 1)
            throw new IOException("fabric.mod.json needs schemaVersion: 1.");
        if (!(metadata.get("depends") instanceof Map<?, ?> dependencies)
                || !dependencies.containsKey("fabric-language-falcon"))
            throw new IOException("Declare depends.fabric-language-falcon in fabric.mod.json.");
        if (!(metadata.get("entrypoints") instanceof Map<?, ?> entries)) throw new IOException("Missing Fabric entrypoints.");
        Map<String, String> standardSources = new java.util.TreeMap<>();
        int count = 0;
        for (var group : entries.entrySet()) {
            if (!(group.getValue() instanceof List<?> values)) throw new IOException("Entrypoints must be arrays.");
            for (Object value : values) {
                if (!(value instanceof Map<?, ?> entry) || !"falcon".equals(entry.get("adapter")))
                    throw new IOException("This source builder supports Falcon entrypoints only.");
                if (!List.of("main", "client", "server").contains(group.getKey()))
                    throw new IOException("Unsupported lifecycle entrypoint: " + group.getKey());
                String spec = string(entry, "value"); String[] parts = spec.split("::", -1);
                if (parts.length > 2) throw new IOException("Invalid entrypoint: " + spec);
                String functionName = parts.length == 2 ? parts[1] : "main";
                Path source = contained(root, parts[0]);
                if (!parts[0].startsWith("falcon/") || !(parts[0].endsWith(".fc") || parts[0].endsWith(".falcon")))
                    throw new IOException("Entrypoint must be a Falcon file under falcon/.");
                ModuleLoader loader = new ModuleLoader();
                Ast.Program program = loader.load(source, Files.readString(source));
                Checker checker = new Checker(); checker.check(program, false);
                if (!checker.errors.isEmpty()) {
                    FalconError error = checker.errors.get(0);
                    throw new IOException(loader.diagnostic(error, source.toString(), Files.readString(source)));
                }
                boolean valid = program.functions().stream().anyMatch(f -> f.key().equals(functionName)
                        && f.parameters().isEmpty() && f.result() == Ast.Type.VOID);
                if (!valid) throw new IOException("Entry function must exist, take no arguments and return void: " + spec);
                for (var standard : loader.standardSourceFiles().entrySet()) {
                    String resource = "stdlib/" + Path.of(standard.getKey()).getFileName();
                    String previous = standardSources.putIfAbsent(resource, standard.getValue());
                    if (previous != null && !previous.equals(standard.getValue())) throw new IOException("Conflicting standard library: " + resource);
                }
                for (String dependency : loader.sources().keySet()) {
                    if (loader.standardSourceFiles().containsKey(dependency)) continue;
                    Path dependencyPath = Path.of(dependency).toAbsolutePath().normalize();
                    if (Files.exists(dependencyPath) && !dependencyPath.startsWith(root.resolve("falcon"))
                            && !dependencyPath.startsWith(root.resolve("stdlib")))
                        throw new IOException("Import outside falcon/ would not be bundled: " + dependency);
                }
                count++;
            }
        }
        if (count == 0) throw new IOException("At least one Falcon entrypoint is required.");
        List<Path> files = new ArrayList<>(); files.add(root.resolve("fabric.mod.json"));
        collect(root, "falcon", files, true);
        collect(root, "assets", files, false);
        collect(root, "data", files, false);
        collect(root, "stdlib", files, true);
        if (Files.isRegularFile(root.resolve("LICENSE"))) files.add(contained(root, "LICENSE"));
        Object icon = metadata.get("icon");
        if (icon instanceof String name) {
            Path iconPath = contained(root, name);
            if (!Files.isRegularFile(iconPath)) throw new IOException("Mod icon not found: " + name);
            if (!files.contains(iconPath)) files.add(iconPath);
        } else if (icon != null) throw new IOException("Use a single icon path for this source builder.");
        Path destination = (output == null ? root.resolve("build/libs") : output.toAbsolutePath()).normalize();
        if (destination.startsWith(root.resolve("falcon")) || destination.startsWith(root.resolve("assets"))
                || destination.startsWith(root.resolve("data")) || destination.startsWith(root.resolve("stdlib")))
            throw new IOException("Output cannot be inside bundled folders.");
        Files.createDirectories(destination);
        Path result = destination.resolve(id + "-" + version + ".jar");
        Path temporary = Files.createTempFile(destination, ".falcon-mod-", ".jar");
        out.println("Falcon mod: checked " + count + " entrypoint(s); bundling " + files.size() + " files...");
        try {
            try (var jar = new JarOutputStream(Files.newOutputStream(temporary))) {
                var written = new java.util.HashSet<String>();
                for (Path file : files.stream().distinct().sorted().toList()) {
                    String name = root.relativize(file).toString().replace('\\', '/');
                    written.add(name);
                    JarEntry entry = new JarEntry(name); entry.setTime(0);
                    jar.putNextEntry(entry); Files.copy(file, jar); jar.closeEntry();
                }
                for (var standard : standardSources.entrySet()) {
                    if (!written.add(standard.getKey())) continue;
                    JarEntry entry = new JarEntry(standard.getKey()); entry.setTime(0);
                    jar.putNextEntry(entry); jar.write(standard.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8)); jar.closeEntry();
                }
            }
            Files.move(temporary, result, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
        out.println("Built Fabric mod: " + result);
        out.println("Install this JAR alongside Fabric Language Falcon and the dependencies in fabric.mod.json.");
        return result;
    }

    private static String string(Map<?, ?> map, String name) throws IOException {
        if (map.get(name) instanceof String value && !value.isBlank()) return value;
        throw new IOException("Missing string field: " + name);
    }

    private static Path contained(Path root, String name) throws IOException {
        if (name.contains("\\") || Path.of(name).isAbsolute()) throw new IOException("Use a relative resource path: " + name);
        Path candidate = root.resolve(name).normalize();
        if (!candidate.startsWith(root) || !candidate.toRealPath().startsWith(root))
            throw new IOException("Resource escapes the mod project: " + name);
        if (Files.isSymbolicLink(candidate)) throw new IOException("Symlink resources are not bundled: " + name);
        return candidate;
    }

    private static void collect(Path root, String folder, List<Path> files, boolean sourceOnly) throws IOException {
        Path directory = root.resolve(folder);
        if (!Files.exists(directory)) return;
        if (Files.isSymbolicLink(directory)) throw new IOException("Symlink folder is not bundled: " + folder);
        try (var paths = Files.walk(directory)) {
            for (Path file : paths.toList()) {
                if (Files.isSymbolicLink(file)) throw new IOException("Symlink is not bundled: " + file);
                if (!Files.isRegularFile(file)) continue;
                String name = file.getFileName().toString();
                if (name.startsWith(".") || name.endsWith(".key") || name.endsWith(".pem") || name.endsWith(".p12")) continue;
                if (!sourceOnly || name.endsWith(".fc") || name.endsWith(".falcon") || name.equals("module.json")) files.add(file);
            }
        }
    }
}
