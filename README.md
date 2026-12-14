# StarFlow 1.8.9

StarFlow is a Minecraft 1.8.9 client project based on MCP919 decompiled sources. The repository contains the Minecraft sources and resources, Gradle build configuration, and StarFlow's LWJGL platform and audio code. The project is under active development.

## Current status

- The game uses GLFW/LWJGL 3 window, keyboard, and mouse adapters. Some LWJGL 2 APIs and dependencies remain; the migration is incomplete.
- Minecraft's `SoundHandler` is connected to StarFlow's `SoundManager` and OpenAL implementation. Source code includes resource loading, playback, streaming audio, and scheduling components; runtime performance and compatibility still require validation.
- Mixin dependencies and a configuration file are present, but the current configuration declares no mixins. This does not mean features are already injected through Mixin.
- No `src/test` automated test source set is configured.
- `.agents/ERROR.md` contains a historical runtime log; it is not a report of the current build result.

## Build and run

Development uses JDK 25, while Java compilation targets Java 8 bytecode (`options.release = 8`). The Gradle Wrapper is 9.9.3; the build configures LWJGL 3.4.3, Mixin 0.8.7, and Shadow 9.6.1.

```bash
./gradlew compileJava
./gradlew RunClient
./gradlew shadowJar
```

On Windows, use `gradlew.bat`. `RunClient` launches the development client from the repository's `run/` directory. Packaged JARs are written to `build/libs/`. Native LWJGL artifacts are selected for the host operating system.

## Repository layout

```text
StarFlow-1.8.9/
├── .agents/                 Repository agent instructions and local diagnostics
├── .agents/                 Agent instructions, project notes, and local diagnostics
├── tools/                   Developer utilities
├── src/main/java/
│   ├── io/starflow/         StarFlow platform and audio implementation
│   └── net/minecraft/       Minecraft 1.8.9 sources
├── src/main/resources/      Game assets, OptiFine docs, and Mixin config
├── build.gradle.kts         Gradle build configuration
└── gradle/                  Gradle Wrapper configuration
```

## Documentation and tools

- [Audio development notes](.agents/audio-development.md): implementation boundaries and items still needing validation.
- [Developer tools](.agents/developer-tools.md): usage for the tree, directory comparison, and legacy resource cleanup utilities.
- Minecraft/OptiFine format references remain under `src/main/resources/doc/` with the game resources.

## Development constraints

- Keep Java 8 bytecode compatibility and build with the configured Java 25 toolchain.
- Keep the OpenGL rendering path. Handle the LWJGL 2 to LWJGL 3 migration incrementally; do not assume it is complete.
- Preserve vanilla behavior. Do not add Forge/FML dependencies or modify existing Forge residue.
- Compilation alone does not establish runtime correctness. Validate window, input, audio, and native-library changes in the client where practical.

## License and upstream sources

See [LICENSE](LICENSE). The source base comes from [MCP919](https://github.com/Marcelektro/MCP-919); build and LWJGL 3 integration draw on [MCP919-LWJGL3-Gradle](https://github.com/RATMC/MCP919-LWJGL3-Gradle). Distribution must follow applicable licenses and Minecraft terms; do not bundle a complete copy of the game.
