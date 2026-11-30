# Progress â€” 2026-11-30

## User-confirmed Minecraft test
- Falcon Chat Macro works in Minecraft.
- Key binding is visible and configurable in Minecraft Controls.
- Mod Menu does not offer a configuration screen for this mod yet.
- This is a user report; the agent did not observe the game or confirm the exact game/loader/OS versions.

## Next session
- Add Mod Menu configuration integration for the chat macro (text/command editor and save).
- Keep normal Minecraft Controls for key rebinding.
- Confirm exact tested Minecraft, Fabric Loader and Fabric API versions before expanding the support matrix.

## Locations
- Standalone repo checkout: C:/Users/ASUS/AppData/Local/Falcon/dev/minecraft-fabric
- Remote: https://github.com/nexaridev/minecraft-fabric
- Macro source: examples/chat-macro-1.21.1/falcon/client.fc in that checkout.
- Runtime source: runtime-src/falcon; adapter: adapter-src/FalconLanguageAdapter.java.
- Logo: icons/fabric-language-falcon.svg (for the language adapter, not the macro).
- Local distributables: Falcon checkout build/fabric/falcon-chat-macro-1.21.1-0.1.0.jar and fabric-language-falcon-0.1.0.jar.
- Macro config: game config/falcon_macro/message.txt; default key B; slash prefix sends a command.

## Git state / pending publication
- minecraft-fabric main pushed through 2973ade; experimental v0.1.0 published before the chat-macro/logo additions.
- Chat-macro example and logo are local additions and have not been committed/pushed or uploaded as release assets.
- Main Falcon checkout contains uncommitted embedded-runtime/Java-interop/integration changes; preserve them.
- Last full Falcon suite: 278 passed. Standalone test.ps1 passed module checks, packaged execution and nine embedded/interop checks.
- Chat macro source passed checking; game operation now confirmed by user.
- TASKS.md includes direct use java:... imports; not implemented. Broad Java/Kotlin equivalence and all-version compatibility are not complete.
## Architecture update — 2026-11-30
- Implemented direct Java imports, runtime static overload selection/constructors,
  multi-method public-interface proxies and source mod init/build commands.
- Added modular loader/config/tasks/Brigadier/events and a 1.21.1 gameplay profile.
- New welcome example is source-checked and packaged; deliberately not game-tested.
- Runtime/module version 0.2.0; sources and artifacts prepared for GitHub publication.
- Validation: 288 core tests, 7 editor tests, 19 standalone embedded/interop/packaging checks, 14 module source checks and four packaged examples.
- Mod Menu configuration UI remains pending; this update does not implement screens or Java inheritance.
