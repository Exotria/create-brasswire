# Create: Brasswire

A point-to-point typed signal, logic, and analog telemetry addon for **Create 6.0** on **Minecraft 1.21.1 (NeoForge)**, with native support for **moving Create contraptions** and **Create Aeronautics / Sable** sublevels.

> **Status:** Phases 1–4 implemented on `1.21.1` NeoForge — 3×3 multi-chip surface grids, 67 logic gates, analog Redstone & Create 6.0 bridges, moving Create contraption circuits & rendering, Sable Vehicle Sensor, **ultra-low-lag Wire Telemetry Screens**, survival crafting recipes, `/brasswire` server diagnostics, JEI/EMI info pages, Jade tooltips, and optional addon soft-compat SPI!  
> Run `./gradlew test` for headless core tests or `./gradlew build` to assemble `build/libs/create_brasswire-*.jar`.  
> Read the full specification in [`docs/DESIGN.md`](docs/DESIGN.md).

## Key Capabilities

- **3×3 Compact Surface Micro-Chips:** Place up to **9 independent 4×2×4 px chips** side-by-side in a 3×3 grid on any block face (floor, ceiling, or wall), freely mixing `Wire Gate` (67 operations), `Constant Value`, `Wire Button`, and `Wire Indicator` chips on the same surface—or packing up to 9 Redstone/Display/Wireless/Logistics bridge chips per face. Every chip dynamically updates its baked texture to reflect its exact function, mode, or live state, with per-chip breaking, pick-block, Jade, and Engineer's Goggles inspection.
- **Typed Point-to-Point Wiring:** `Number` (`double`), `String`, and `Vector3` signals routed with a two-step Wiring Tool, scroll-wheel port selector HUD, dyeable catenary wires, and live inspection tooltips.
- **Clean Analog Redstone (`0–15`) & Create 6.0 Links:**
  - Non-self-feedback **Redstone Bridge** with exact `0–15` analog, digital, and comparator modes, built-in scaling (`Raw 0–15`, `Normalized 0.0–1.0`, custom `[Min, Max]`), and hysteresis/deadband anti-chatter.
  - Bidirectional **Display Link** bridge (`DisplayTarget` with auto-parsed numeric extraction + `DisplaySource`).
  - Wireless **Redstone Link** bridge with 2-item frequency slots, exact `0–15` analog fidelity, scaling/hysteresis, and Sable-aware range checks.
  - **Stock / Logistics Link** bridge (with safeguards against empty cache summaries on chunk load).
- **Moving Create Contraptions:** Shared `WireGraphHost` engine driving relative-offset wire graphs inside trains, bearings, gantries, and pistons via `MovementBehaviour`.
- **Create Aeronautics / Sable Sublevels:** First-class `SableCompanion` integration for sublevel-safe distances, assembly/disassembly/rotation persistence, and a **Sable Vehicle Sensor** block exposing global position, pitch/yaw/roll, and velocity.
- **Clean Visuals & Server Safety:** Long-distance and cross-sublevel wires fade out and become **invisible** past the visual cutoff (no sky-spanning spaghetti), paired with zero forced chunk loads, zero global `SavedData` sprawl, Redstone rate limiting, and per-chunk/contraption budget circuit breakers.
- **Optional Addon Soft-Compat:** Modular integration targets for *Create: Radars* (`5.0+` Data Link) and *Create Aeronautics: Gadgets & Gizmos* (`2.0+` Advanced Data Link).

## Target Platform & Dependencies

| Component | Target Version |
| :--- | :--- |
| Minecraft | `1.21.1` |
| Mod Loader | NeoForge `21.1.x` |
| Java | `21` |
| Mod ID | `create_brasswire` |
| Create | `6.0.10-280` (with Ponder `1.0.82`, Flywheel `1.0.6`, Registrate `MC1.21-1.3.0+67`) |
| Sable Companion | `1.6.0` (bundled via `jarJar`) |
| Optional Soft-Compat | Create: Radars `5.0+`, Create Aeronautics: Gadgets & Gizmos `2.0+` |

## License & Attribution

- **Inspiration & Clean-Room Implementation:** **Create: Brasswire** is heavily inspired by **Wiremod** for Garry's Mod and the classic **Greenstone Wire Mod** for early Minecraft (1.2.5). It is a clean-room implementation written completely from scratch and does **not** use any code or assets from either project.
- **Create Compatibility:** Create's source code is licensed under the **MIT License**, while Create's assets (`src/main/resources/assets/`) are **All Rights Reserved**. **Create: Brasswire** ships 100% original textures, models, sounds, and Ponder scenes and does not redistribute Create assets.
- **Disclaimer:** Create: Brasswire is an unofficial community addon and is not affiliated with or endorsed by The Create Team / The Creators of Create.

## Documentation

- [Technical Design Document](docs/DESIGN.md)
