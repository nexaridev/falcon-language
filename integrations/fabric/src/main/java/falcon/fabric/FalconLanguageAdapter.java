package falcon.fabric;

import falcon.EmbeddedScript;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;

/** Fabric lifecycle entrypoints backed by scripts shipped in the declaring mod. */
public final class FalconLanguageAdapter implements LanguageAdapter {
    private static final Set<String> TYPES = Set.of("net.fabricmc.api.ModInitializer",
            "net.fabricmc.api.ClientModInitializer", "net.fabricmc.api.DedicatedServerModInitializer");

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        if (!TYPES.contains(type.getName()) || !type.isInterface())
            throw new LanguageAdapterException("Falcon supports main, client, and server initialization entrypoints only.");
        String[] parts = value.split("::", -1);
        String resource = parts[0];
        String function = parts.length == 1 ? "main" : parts[1];
        if (parts.length > 2 || !function.matches("[\\p{L}_][\\p{L}\\p{N}_]*")
                || !resource.startsWith("falcon/") || resource.contains("\\")
                || List.of(resource.split("/", -1)).stream().anyMatch(p -> p.equals("..") || p.isEmpty())
                || !(resource.endsWith(".fc") || resource.endsWith(".falcon")))
            throw new LanguageAdapterException("Use falcon/path.fc::function as the Falcon entrypoint.");
        Path script = mod.findPath(resource).orElseThrow(() ->
                new LanguageAdapterException("Missing Falcon script '" + resource + "' in mod " + mod.getMetadata().getId()));
        String modId = mod.getMetadata().getId();
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> "Falcon entrypoint " + modId + ":" + value;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            }
            FabricLoader loader = FabricLoader.getInstance();
            List<String> context = List.of(modId, mod.getMetadata().getVersion().getFriendlyString(),
                    loader.getEnvironmentType().name().toLowerCase(java.util.Locale.ROOT),
                    loader.getConfigDir().resolve(modId).toString(),
                    loader.getModContainer("minecraft").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("unknown"));
            try {
                EmbeddedScript.run(script, function, context, System.out, 1_000_000);
            } catch (Exception error) {
                throw new IllegalStateException("Falcon mod '" + modId + "' failed at " + value + ": " + error.getMessage(), error);
            }
            return null;
        }));
    }
}
