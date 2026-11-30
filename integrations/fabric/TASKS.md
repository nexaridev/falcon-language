# Roadmap / task list

These are planned features, not claims about current compatibility.

- [x] Direct JVM class imports and runtime public static calls/constructors, for example:
  ```fc
  use java:net.minecraft.client.MinecraftClient
  use java:org.lwjgl.glfw.GLFW
  ```
  Implemented with runtime names, overload selection and explicit-signature fallback.
- [ ] Compile-time Java member/type validation, full editor signatures and automatic game remapping.
- [x] Multi-method/multiple-public-interface proxies (without class inheritance).
- [x] Source mod scaffolding/packaging with `falcon mod minecraft init/build`.
- [x] Modular event, command, configuration, scheduling and basic 1.21.1 text/player helpers.
- [ ] Typed Java object references and compile-time overload selection.
- [ ] Java class inheritance/overrides.
- [ ] Java annotations and mixin-compatible bytecode generation.
- [ ] Gameplay helpers for registries, items/blocks, commands, players and worlds.
- [ ] Client rendering, screens, networking and richer player-input helpers.
- [ ] Key binding profiles for later 1.21 and 26.x, including modern categories.
- [ ] In-game automated smoke tests for client, dedicated server and callbacks.
- [ ] Verify a concrete Minecraft/Fabric/Java/OS version matrix before promising support.
- [ ] VS Code completions and signatures for Java classes and module submodules.
- [ ] Replace reflection strings with version-aware typed Java calls in the language.

Current implementation: modular source library, Fabric lifecycle adapter,
public reflection bridge, single/multi-method interface callbacks, event helpers,
SLF4J logging and a source-checked Minecraft 1.21.1 key-binding profile.
The full Java mod translation goal is not complete.
