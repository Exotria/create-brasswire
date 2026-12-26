# Create: Wiremod

A Wiremod-inspired point-to-point logic, sensor, and signal routing mod for **Minecraft 1.21.1 (NeoForge)**, built natively for **Create 6.0**, moving **Create contraptions**, and **Create Aeronautics / Sable** sublevels.

> **Status:** Design phase (docs-only repository). No mod source code has been committed yet.
> Read the full specification in [`docs/DESIGN.md`](docs/DESIGN.md).

## Key Capabilities

- **Universal Wire Gate:** A single configurable `Wire Gate` block mirroring Garry's Mod Wiremod's Gate tool—covering arithmetic, comparison, logic, memory/time (including smoother & PID controller), string, and vector operations.
- **Typed Point-to-Point Wiring:** `Number` (`double`), `String`, and `Vector3` signals routed with a two-step Wiring Tool, scroll-wheel port selector HUD, dyeable catenary wires, and live inspection tooltips.
- **Redstone & Create 6.0 Link Integration:**
  - Analog (`0–15`), digital, and comparator Redstone Bridge.
  - Bidirectional **Display Link** bridge (`DisplayTarget` with auto-parsed numeric extraction + `DisplaySource`).
  - Wireless **Redstone Link** bridge with 2-item frequency slots and Sable-aware range checks.
  - **Stock / Logistics Link** bridge (with safeguards against empty cache summaries on chunk load).
- **Moving Create Contraptions:** Shared `WireGraphHost` engine driving relative-offset wire graphs inside trains, bearings, gantries, and pistons via `MovementBehaviour`.
- **Create Aeronautics / Sable Sublevels:** First-class `SableCompanion` integration for sublevel-safe distances, assembly/disassembly/rotation persistence, and a **Sable Vehicle Sensor** block exposing global position, pitch/yaw/roll, and velocity.
- **Optional Addon Soft-Compat:** Modular integration targets for *Create: Radars* (`5.0+` Data Link) and *Create Aeronautics: Gadgets & Gizmos* (`2.0+` Advanced Data Link).

## Target Platform & Dependencies

| Component | Target Version |
| :--- | :--- |
| Minecraft | `1.21.1` |
| Mod Loader | NeoForge `21.1.x` |
| Java | `21` |
| Mod ID | `create_wiremod` |
| Create | `6.0.10-280` (with Ponder `1.0.82`, Flywheel `1.0.6`, Registrate `MC1.21-1.3.0+67`) |
| Sable Companion | `1.6.0` (bundled via `jarJar`) |
| Optional Soft-Compat | Create: Radars `5.0+`, Create Aeronautics: Gadgets & Gizmos `2.0+` |

## Documentation

- [Technical Design Document](docs/DESIGN.md)
