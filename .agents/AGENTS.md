# StarFlow Project Rules

## Project

StarFlow is an independent Minecraft 1.8.9 PvP client based on MCP919-LWJGL3-Gradle.

- Java 25 development; preserve Java 8 compatibility.
- Keep OpenGL. Do not introduce Vulkan.
- The project still uses both LWJGL 2 APIs and LWJGL 3 dependencies. Do not assume migration is complete.
- Preserve vanilla behavior.

## Development

- Understand the requested change before editing.
- Inspect only relevant files and call sites.
- Find the root cause before changing code.
- Prefer the smallest complete fix.
- Preserve existing working code.
- Do not expand the task or modify unrelated files.
- Ask only when ambiguity would materially affect the implementation.
- Do not create placeholder code or disable functionality to hide errors.

## Constraints

- Do not add Forge/FML dependencies.
- Do not modify existing Forge residue. The user handles it manually unless explicitly authorized.
- Do not perform a full LWJGL migration unless requested.
- Avoid unnecessary dependencies, frameworks, abstractions, and duplicate utilities.
- Keep resource ownership, threading, and cleanup correct.
- Do not block the game or render thread with avoidable I/O or heavy work.

## Performance

Do not optimize by guesswork. Consider frame time, 1% lows, CPU/GPU usage, memory, GC, allocations, draw calls, and thread contention when relevant.

Compilation does not prove runtime correctness. Test affected behavior where practical.

## Efficiency

- Keep context usage and token consumption low.
- Do not repeatedly read unchanged files.
- Avoid broad repository scans and unnecessary web searches.
- Do not use multiple agents for routine tasks.
- Do not write lengthy plans, progress reports, or documentation unless requested.
- Do not add Skills or scripts for one-off tasks.
- Stop when the requested work is complete.

## Response

Use concise Chinese by default.

Report only changes, verification results, and important remaining issues. Be honest about anything not tested.