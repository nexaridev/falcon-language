# Fabric Language Falcon (experimental)

The standalone module, runtime source, detailed authoring guide, tests and releases
are published at https://github.com/nexaridev/minecraft-fabric.

Build the adapter from this Falcon checkout on Windows:

```powershell
.\integrations\fabric\build.ps1
```

Or clone the standalone repository and run its build.ps1/test.ps1. Both builds
produce a mapping-independent Fabric language adapter and an example mod JAR.
The module source is installed into a mod's falcon/ script folder with:

```sh
falcon install nexaridev/minecraft-fabric --release v0.1.0 --name minecraft
```

Also put the adapter JAR into Minecraft's mods folder. Source installation alone
does not install a Fabric mod. Follow the standalone README for mod metadata,
script/resource layout, logging, events, Java calls, mappings and packaging.

The source module is split into context.fc, java.fc, events.fc, logging.fc,
mappings.fc and input/v1_21_1.fc; __init__.fc is a small context facade.
The runtime supports lifecycle entrypoints and public Java reflection, including
functional-interface callbacks. It does not generate JVM classes or mixins.
The 1.21.1 keybinding profile is source-checked, not verified inside Minecraft.

278 Falcon tests passed, including JAR imports and retained Java callbacks.
The standalone package builds, passes nine runtime regression checks, checks
all source modules/examples, and executes its example JAR with real SLF4J.
No Minecraft client/server or OS/version compatibility matrix has been tested.
The 1.21–26.4 range is a design target, not a verified support claim.

See TASKS.md for direct Java-import syntax and the remaining compiler roadmap.
Apache-2.0. Minecraft and Fabric are separate projects.

## 0.2.0 architecture and packaging

The modular source library, gameplay examples, architecture and build guide live in
[nexaridev/minecraft-fabric](https://github.com/nexaridev/minecraft-fabric).
Falcon now accepts `use java:java.lang.Math` and supports public static calls,
constructors and static field reads. Java references remain `any`; mappings and
Java overload validation are runtime concerns.

Use `falcon mod minecraft init <empty-folder>` to scaffold a source mod and
`falcon mod minecraft build <folder>` to produce `build/libs/<id>-<version>.jar`.
The latter checks lifecycle entry functions and bundles only source/resource
folders and the used standard libraries; the adapter is installed separately.
Multi-interface Java proxies are available through `libraries/java.fc`.
The new welcome example was not launched in Minecraft.
