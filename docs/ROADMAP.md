# Create: Brasswire — Master Roadmap & To-Do List (v17)

> **Constitution & Agent Workspace:** Engineering guardrails, workflow rules, and coding standards now live in `AGENTS.md`. Active workspace pointers and verified commands live in `AGENT_NOTES.md`, and known stack/version gotchas live in `PITFALLS.md`.
>
> **Implementation Note:** Audited against `v0.4.3-alpha.1` and updated with locked-in codebase decisions (pure relative-offset wiring + `notifyNodeMoved` hook, full-block-only 3D lugs, Tier 1–3 Blank Chip substrates with graceful pre-release migration, v17 `PortType` colors, and config-gated Priority 5B).
>
> **Design Inspirations & Clean-Room Lineage:** Primarily inspired by Garry's Mod *Wiremod* (and GMod *Catmull-Rom Cameras*), *Create* / *Sable*, classic Minecraft wiring mods (*GreenStone*, *I/O*), and *Voices of the Void*, plus minor and comparative-audit inspirations—all reimagined from scratch with 100% original diegetic Create/brass code and assets (`AGENTS.md` Pillar 8). See **`docs/INSPIRATIONS.md`** for the full feature-by-feature lineage ledger.

---

## Core Architectural & Cohesion Pillars (Locked In)

* **Cohesion & Unification Principles (The "One World" Spine)**:
  * **One Core Law — Everything is *Resonance & Phase***: Create kinetics, signal processing, chip etching, Deep Dark bio-acoustics, and dimensional anomalies all obey the same three variables (**Frequency, Amplitude, Phase**). Kinetic stress jitter and magnetic field noise introduce **phase drift** into `Precision Etcher` runs; Wardens are biological infrasonic resonators; Out-of-Phase Echoes and the Harmonic Leviathan are entities slipped out of phase with the world's baseline frequency. Mastering the `Oscilloscope` for Dynamo and factory tuning teaches the exact skill needed for Harmonic Vaults, Warden stasis, and the Leviathan.
  * **The Harmonic Dynamo (Kinetic-Linked Field Bus — No FE/RF Grid)**: Instead of adding another electrical energy bar, high-tier Resonance/Etching hardware is powered by a Create-driven spinning electromagnet (**Harmonic Dynamo**) that supplies a **magnetic field bus**. Its output follows a non-linear PID-friendly curve: a **narrow resonance RPM sweet-spot**, **load-dependent target-RPM drift** as machines draw from the bus, and **magnetic hysteresis (lag)**—turning Create RPM control + Brasswire PID loops into the core electrical gameplay. Keeping `TargetDelta` within $\pm 2\%$ for a full cycle triggers a **Pure Field** bonus state.
  * **The Brass Punchcard as the "Universal USB Stick"**: Every subsystem reads or writes physical **Brass Punchcards** (stamped/read via a bidirectional `Brass Card Deck` or `Carousel` and wiped back to blank in an `Ultrasonic Bath`)—looted cards from Makers Caches and Harmonic Vaults carry mob-repel frequencies, Etcher blueprints, or Automaton memory fragments; Resonant Dishes stamp decoded anomaly bearings onto cards for the Holo-Table or Clockwork Drones; the same cards store `NetworkKeys` for Wireless Radios and Recall Anchors.
  * **One Shared Mystery & Soft Breadcrumbs (Sandbox-First Progression)**: Ancient Cities, Resonant Ore, Makers Supply Caches, Harmonic Vaults, the micro-phased Sentinel, Wardens, Echoes, and the Harmonic Leviathan share one continuous backstory delivered through the **Salvaged Automaton Head**. Progression uses **Soft Breadcrumbs** with zero hard quest locks—veteran players can sequence-break freely if they know the math, while the Automaton Head's **Self-Test Bounties**, Makers Caches, and Harmonic Vaults act as discovery accelerators and diegetic tutorials.
  * **Rare by Foot, Reliable by Sensor (Exploration Loop)**: Outside key progression areas like the Deep Dark and Ancient Cities, **Makers Supply Caches** and **Harmonic Vaults** spawn buried inside stone pockets with no surface tells. Players who build the sensor suite (`Resonant Dish` + `Oscilloscope` + `Brass Card Deck` + `Holo-Table` + Sentinel) can triangulate their faint carrier beacons reliably, turning exploration into a sensor-rewarded treasure hunt.
  * **Hybrid Diegetic UI (Physical Dials + "Three-Screen" Standard)**: Core machines feature tiny physical brass needles, coil glow intensity, or status LEDs for at-a-glance workshop feedback. All detailed telemetry, curves, spatial plots, and logs stay strictly wired to the same three diagnostic blocks: **`Oscilloscope`** (*Right now*: live waves, Dynamo field error, RPM, stress, PID error, Warden agitation), **`Holo-Table`** (*Where*: 3D Resonant Ore grid, Dish bearings, Black-Box crash replays), and **`Black-Box Logger`** (*What happened*: Automaton transcripts, Recall trips, anomaly bookmarks)—plus `WireTouchscreen` for companion config.
  * **Hybrid Hardware Consolidation ("One Tool, Five Jobs")**: Keep core signal-cleaning stages modular (`Harmonic Dynamo`, `Wave Generator`, `Drift Blocker`, `Filter`, `PID / Logic Chips`, `Precision Etcher`, `Ultrasonic Bath`) for rich wiring puzzles, while consolidating redundant I/O and utility blocks: bidirectional **`Brass Card Deck`** (Reader/Writer), bidirectional **`Wireless Transceiver`** & **`Subterranean Telegraph`**, a single multi-purpose **`WireSpeaker`**, consolidated **`Entity & Spill Census`** + **`Sublevel / Contraption Sensor`**, and **2 core Tier 3 crafting machines** (`Precision Etcher` + `Resonant Calibrator`).

* **Implementation Order**: Execute **Priority 0 (Architectural Audit)** first, then strictly execute **Priority 1 → Priority 2 → Priority 2.5 (Core Spine Hardening) → Priority 3 → Priority 4 → Priority 5A → 5B → 5C** in order. Treat **P0–P3** as self-contained, shippable **Core Platform** milestones; gate **P5B** (buried worldgen, Echoes, Warden containment, Leviathan) behind clean server config / datapack toggles so modpacks can enable or disable the expansion independently.

* **Chips Are the Cost (Free Wires & Tiered Blank Substrates)**: Wiring between devices is free; survival progression and material costs live in the chips and mounting hardware. All 3×3 micro-modules map to **three stackable Blank Chip tiers** (**Tier 1 Blank Brass Chip**, **Tier 2 Blank Electron Chip**, **Tier 3 Blank Precision Chip**) that the Toolgun flashes on placement—and that the Create Schematicannon (`ISpecialBlockItemRequirement`) and Circuit Duplicator consume cleanly without forcing players to pre-craft dozens of niche gate items. *(Pre-release migration guardrail: outdated alpha blocks/items should fail safely and show a clear "outdated/replace" indicator instead of crashing saves.)*

* **Scope & Identity Guardrail (Information Technology & Utility)**: Keep all wearable Curios and personal gadgets strictly within **info-tech, avionics, and hands-free utility** (e.g., `Brass Transponder`, `Variometer`, `Waypoint Monocle`, `Drogue Chute`, `Logic Headlamp`, `Logic Magnet`, `Distress Flare`, `Phase-Shift Harness`). Exclude combat armor, weapons, stat-sticks, global keybind bloat, and auto-drinking potion/milk flasks.

* **Extended Signal Types — `PortType.TARGET`, `PortType.ITEM_FILTER`, & `PortType.LOG_BUFFER`**:
  * **Type Color-Coding**: Brass = `Number`, Cyan = `String`, Emerald = `Vec3`, Amber = `ItemFilter`, Crimson = `LogBuffer`, Violet = `Target`.
  * **`PortType.TARGET`**: Dedicated wire type for passing Entity UUIDs, Sable Sublevel IDs, and Camera Block references cleanly from sensors into actuators/viewports, with lightweight `TargetValid / IsLoaded` checks and graceful zeroing when refs outlive dead/unloaded entities.
  * **`PortType.ITEM_FILTER`**: First-class wire type carrying a `MatchSpec`—either an exact `ItemStack` (`ItemId` + optional `Count`) or a NeoForge `Ingredient` / `TagKey<Item>` predicate (e.g., `#minecraft:planks`). Feeds directly into `Network Stock Link`, `Wired Stock Requester`, `Manifest Chip`, `Wired Filter Coupler`, `Wired Articulated Arm`, and `Entity & Spill Census` without typing raw item ID strings by hand.
  * **`PortType.LOG_BUFFER`**: Lightweight, read-only immutable ring buffer (32–64 timestamped entries max) emitted by `Black-Box Logger` chips and `Player Telemetry Link`s, and consumed by `WireScreen` (Event Log Mode), `Topographic Holo-Table` (Flight-Recorder Playback), or `Computer Interface` peripherals. Only propagates when a new entry is logged (`0` idle cost).
  * All extended types remain compatible with `PortType.ANY` (RAM/ROM, Wireless Radio, Mux, Sample-and-Hold, Screens).

* **Clean Data vs. Presentation Boundaries (Coupling Guardrails)**:
  * **Decouple**: Event storage (`Black-Box Logger` → `WireScreen` / `Holo-Table`), fault latching (`Master Caution / Fault Latch` → Klaxon + Annunciator Grid), spatial tracking (`Entity & Spill Census` / `Sublevel Proximity` / `Laser Designator` → Map/Radar/Autopilot), and coordinate-space math (centralized `SpaceTransform` utility for all world-space ↔ Sable/Aeronautics sublevel transforms).
  * **Keep Coupled**: Oscilloscope rolling history stays client-side inside `WireScreen` (never stream sample arrays over the server wire graph); Ledger spreadsheet math stays inside `WireScreen`; display formatting (`%`, `mm:ss`, decimal rounding, threshold colors) stays strictly at the final display layer (`WireScreen` / `WireHUD`) so wires always carry raw numbers.
  * **Config Cloning (`ClipboardCloneable`) vs. Swappable Data (`Brass Punchcards`)**: Implement Create's `ClipboardCloneable` (`writeToClipboard` / `readFromClipboard`) on configurable Brasswire blocks (PIDs, Conditional Chips, Ledger Screens, Manifest Chips, Annunciator Grids) for instant Shift+Right-Click config cloning, with the Brass Toolgun's Copy/Paste mode serving as the non-Create fallback. Reserve **Brass Punchcards** strictly for physical, swappable read-only data cartridges (`WireValue` bundles) that players and automation can hot-swap at runtime.

* **Inline Port Constants (Default Input Values)**: Every chip/gate config GUI allows typing a persistent constant value directly into any input port (persisted in NBT). When a port is unwired, the chip uses its inline constant—eliminating the need to place separate Constant Value chips for parameters like `InMin`/`InMax` on `Remap`, `HighThreshold`/`LowThreshold` on `Hysteresis`, `Target` on `Conditional / Rule Chip`, `Alpha` on `Smooth`, `Frequency`/`Amplitude`/`Phase` on `Wave Generator`, `Freq1`/`Freq2` on `Redstone Link Bridge`, `TargetRPM`/`Enable` on `Wired Speed Regulator`, `ItemId`/`Count`/`Address` on `Wired Stock Requester`, or `FilterItemId`/`FilterEffectId` on `Player Telemetry Link`. Connecting a wire automatically overrides the constant without erasing it.

* **Graph Execution, Determinism & Cycle Safety**: Topologically sort acyclic paths inside `WireGraphEngine` so contraptions behave identically regardless of world orientation or server restart order. Detect feedback loops on graph mutation and enforce an explicit **1-tick delay** on cycle-closing edges (with a hard propagation depth limit) to prevent infinite oscillation or stack overflows.

* **Sable / Overworld Wiring Boundary & Dimension Invariant**: Explicitly forbid physical wire connections bridging between static world blocks and moving Sable/Aeronautics sublevels. Enforce **Wireless Radio / Transceivers** (or mated **`Electromagnetic Docking Couplers`** with built-in cross-seam signal passthrough while docked) for ship-to-ground and ship-to-ship communication. Always treat Sable sublevels as **belonging to their host dimension** (using `SpaceTransform` world-space coordinates for range checks) so moving airships are never falsely blocked by dimensional radio limits.

* **Pure Relative-Offset Wiring, Block-Shift Hook & Physical Span Limits (Schematic & Block-Moving Safe)**:
  * Keep pure relative offsets `(dx, dy, dz)` (plus target `sourceSlot` and receiver-relative routing waypoints) on the receiving node with **zero global UUID `SavedData` registry**—ensuring Create Schematics, Contraptions, Sable sublevels, and copy-paste work natively without UUID collisions.
  * **External Block-Shift Hook (`BrasswireAPI.notifyNodeMoved(level, oldPos, newPos)`)**: Provide a clean public API hook (and optional batch-shift overload for multi-block moves) so Cutaway and other block-moving mods can shift wired blocks cleanly—automatically shifting the moved block's own outgoing `sourceOffset`s and updating every loaded reverse-index subscriber's `sourceOffset` in place.
  * **Pending Connection Buffer (Schematicannon Layer-by-Layer Printing)**: Newly placed blocks hold onto saved cross-block target offsets without pruning them while waiting for partner blocks to be printed, snapping links into place automatically once the partner arrives.
  * **Physical Span Limits**: Cap direct point-to-point wire length (e.g., `16–24` blocks, server-configurable) to preserve spatial engineering; require **Brass Terminal Posts (Junctions)** or **Wireless Transceivers** for long-distance runs.
  * When a moved wire is stretched beyond max range via `notifyNodeMoved`, **do not auto-snap**—turn it **red and inactive** until the blocks return within range.

* **Load Tiers, Lag Alerts, Server Diagnostics & Visual Overclocking**:
  * **Create-Style Load Tier Tooltips (`[High TPS]` / `[High FPS]`)**: Display color-coded **Server Load (TPS)** and/or **Client Load (FPS)** lines (`Low` green / `Moderate` amber / `High — Avoid Spamming` red) in item tooltips and Engineer's Goggles overlays.
    * **`[High TPS]` Defaults & Friction**: Expensive world-scanning/NBT sensors default to **4–5 Hz** (every 4–5 ticks) with a GUI poll-rate slider that turns red with a warning if cranked to 1-tick, per-chunk/sublevel load weights, and server config minimum poll-interval floors.
    * **`[High FPS]` Budgets & Culling**: Heavy renderers enforce client-side distance culling (~32–48 blocks for screen icons/details) and configurable per-player render budgets.
  * **Lag Alert Mechanism & Console Diagnostics**: Track per-chunk/sublevel wire & packet budgets; surface throttled action-bar notices (max once/min), Toolgun Debugger culprit readouts (`380 updates/sec — throttled`), and rate-limited server console `WARN` logs (dimension/sublevel ID, coords, chip type, `updates/sec`).
  * **Admin Emergency Commands**: `/brasswire top` (top 5 highest-update chunks/sublevels), `/brasswire freeze` (pauses all wire graphs), and `/brasswire trip-all` (trips all runaway circuits).
  * **Low-Impact Visual Overheating / Overclocking Effect** *(zero-lag-overhead diagnostic flavor)*:
    * **Stage 1 — Running Hot**: Multiply chip render tint toward cherry-red/orange emissive glow (zero extra draw calls, zero particles).
    * **Stage 2 — Overclocked / Lagging**: Capped to 1 lazy client-side `smoke` particle every 10–15 ticks (within ~16 blocks) + quiet localized buzz/sizzle.
    * **Stage 3 — Thermal Trip (Circuit Breaker)**: Single brass *pop* + one puff of smoke and a tripped red indicator until fixed or reset with a Wrench.

* **UX & Progressive Disclosure Standards**:
  * **3×3 Micro-Module Goggle Focus**: Highlight only the targeted micro-module under the crosshair with a crisp brass wireframe and show *only* its live I/O in Create's Engineer's Goggles overlay; hold `Shift` for a compact 3×3 status overview of all 9 slots.
  * **Progressive Disclosure (`[Simple | Adv]` UI Toggle)**:
    * Unified **`[Simple | Adv]`** toggle in the top-right corner of complex block GUIs via `AbstractBrasswireScreen` (`isAdvancedMode()`). Non-destructive toggling with an amber indicator dot (`•`) whenever any non-default Advanced setting is active; remembers last-used state per block with a client config default.
    * **Port Picker Filtering**: In *Simple* mode, the Toolgun's port picker only exposes core ports; *Advanced* reveals secondary ports (`Debug`, `PlaceFacing`, `ActualPos`, `LoadStrain`, `SignalStrength`, `RemainingStress`, etc.).
    * **Standard Simple vs. Advanced Split**:
      * *PID Controller*: `Simple` = `Setpoint`, single **Responsiveness** preset (*Gentle / Balanced / Snappy*), and **Auto-Tune**; `Adv` = full `Kp / Ki / Kd`, integral windup clamp, deadband, min/max output, and single-wire `Debug` Oscilloscope port.
      * *Wireless Telemetry Transceiver*: `Simple` = Channel name + TX/RX toggle (1-to-1 link); `Adv` = 8–16 signal named bundle mapper, `SignalStrength (0.0–1.0)` output, and directional antenna/range tuning.
      * *Brass Speaker / Klaxon*: `Simple` = Industrial preset dropdown (*Chime, Caution, Klaxon, Radar*) + Volume; `Adv` = custom `SoundId (String)` port, `Pitch / Frequency` modulation (including Infrasound/Ultrasound bands), continuous loop/gate mode, and strobe/steam puff toggle.
      * *Wired Articulated Arm*: `Simple` = `Item` / `Block` / `Sublevel` mode selector + basic `Filter` slot (`AtTarget` waits for settle); `Adv` = `PlaceFacing` & `AlignRotation`, strict NBT/tag matching, custom reach clamp, `ActualPos (Vec3)`, `PositionError`, `LoadStrain (0.0–1.0)`, `PayloadMass`, and `Blocked` fault output.
      * *Conditional / Math Chips*: `Simple` = basic operator (`>`, `<`, `==`) + Threshold; `Adv` = Hysteresis (deadband), rising/falling edge pulse mode, and output invert/latch.
      * *3×3 Micro-Controls*: `Simple` = standard Push-Button, Toggle, or Smooth Slider; `Adv` = per-slot hardware modifiers (**Flip-Up Safety Guard**, **Spring-Return**, **Throttle Detents**, **Keyed Lock**).
      * *`WireScreen` (Config)*: `Simple` = Mode selector, `[x] Auto-Read Mounted Block` toggle, and basic slot/input binding; `Adv` = threshold coloring, update throttle/quantization, custom format strings (`0.0%`, `mm:ss`), full backing-block port list, and exported outputs.
      * *Toolgun Trace Flowchart*: `Simple` = clean node boxes, smart names, and live values; `Adv` = exact port names, wire update frequency (`Hz`), `Blocked`/fault flags, and remote `Brass Terminal Post` **Isolation Breaker** toggling.

* **Server Restarts & Persistent State**:
  * **Persist in NBT / `SavedData`**: RAM/ROM tables, Sample-and-Hold latched values, Black-Box Logger ring buffers (also preserved in `DataComponent` when wrenched/broken), Brass Punchcard immutable `WireValue` bundles (`DataComponent`), Toolgun Blank Chip magazine & screen config (`DataComponent`), inline port constants, compiled Manifest lists & pinned variants, Ledger cell formulas, Cam-Drum Sequencer track grids & playhead state, SplineTrack relative waypoints, Curve/LUT control points, Control Mixer weight matrices, Etched Brass IC internal graphs & custom pinouts, Selector / Shuffle-Bag Randomizer / Ramp Timer state, dressed-wire relative waypoints, Toolgun links (Seat/Sublevel UUIDs), Screen layouts, custom chip/port labels, `WireBlockReader` field bindings, **Automaton `HeadID` memory/transcript archives & completed Self-Test Bounties** (`SavedData` + player/Telemetry Link `HeadID` recovery ref), and the sparse **Resonance Cell Depletion Ledger** (`SavedData` / chunk `DataAttachment`).
  * **Cleanly Reset on World Load**: PID integral accumulators (prevents parked airships from lunging on chunk load), active `FX Emitter` trails, and looping `WireSpeaker` audio until re-triggered.

* **Tunnel-Proof Multi-Mode Toolgun Controls (Zero Custom Keybinds)**:
  * **Plain Right-click (on block)**: Executes the active Toolgun mode and suppresses the target block's native GUI across *all* modes via `Item#onItemUseFirst` (so wiring/placing on chests, furnaces, Schematicannons, or Touchscreens never opens their UI).
  * **`Shift + Right-click` (anywhere — air or looking at a block)**: **Short press** opens the condensed **6-Sector Radial Mode Wheel** (`Wire`, `Chip Placer`, `Chip Browser`, `Configure`, `Utility`, `Settings`); long press is reserved/unused for now.
  * **Plain Scroll (`Wire` mode over wireable block)**: Privileged inline port cycling (blocking hotbar swap; two-column `SplitPortPickerScreen` remains opt-in via client config).
  * **`Shift + Scroll`**: Context-sensitive quick cycling—pinned favorite chips sorted Tier → A-Z (`Chip Placer`), or the 9 `Utility` sub-modes (`Trace`, `Tidy`, `Conceal`, `Copy/Paste`, `Duplicator`, `Label Tool`, `Ruler`, `Mass Inspector`, `Linker`).
  * **Opening Brasswire Block & Chip Configs**: Dedicated **`Configure`** mode on the Radial Mode Wheel (plain Right-click opens Brasswire block/3×3 chip config GUIs directly while still suppressing foreign GUIs), plus empty hand or Create Wrench fallbacks (and `Shift + Right-click` with an empty hand on `WireTouchscreen`). *(Target Pointer / Designator is spun out into its own standalone handheld item so players can carry multiple receivers' pointers simultaneously.)*

* **Consolidated Multi-Mode Chips (Zero Inventory Bloat)**: Group closely related chips into configurable multi-mode items (**FX Emitter** chip for Particles/Trail/Tesla Arc; **Rotary Dial / Keypad** chip), while keeping tactile physical controls distinct where physical silhouette and direct interaction matter.

* **Clean Separation of Block vs. Visual Transforms**: **Phase / Fading Block** stays chunk-baked & fast (`Solid`, `Color`, static block mimic, rate-limited `Light ≤ 2 Hz`); **Brass Holo-Projector** owns all smooth 60 FPS continuous transforms purely client-side with zero chunk rebuilds.

* **Single-Master Screen Auto-Spanning & Shared HUD Engine**:
  * One wired (or direct-mount auto-bound) "master" `WireScreen` (or `WireTouchscreen`) **automatically expands** across adjacent *unwired, coplanar* screens—stopping at any other wired/configured screen as a hard boundary—with a manual `W × H` cap in the config GUI. Render-only claiming (zero fragile multiblock state on contraptions or chunk borders).
  * Config GUI supports **Scale Mode** (**Stretch / Scale Up** vs. **Native Density**), plus 1-click presets and a **Tile/Quadrant Grid Layout** shared with the personal Wired HUD via Create Clipboard.
  * **Shared Unloaded / Stale-Telemetry Widget State**: Whenever a widget's upstream wire source or Wireless Radio channel is unloaded (`LinkValid / SourceLoaded` or `SignalValid == 0`), both in-world `WireScreen`s and the personal **Wired HUD** automatically desaturate/dim the last-known value and display a dashed border or compact `UNLOADED` / `OFFLINE` badge.

* **Physics & Math Safety**: Aggressively sanitize `NaN` / `Infinity` to `0` at the Formula/Expression Gate, Ledger formulas, and before applying any force/torque to Sable physics.

* **Survival Progression (3-Tier Recipe Ladder, Blank Chip Substrates & Closed-Loop Mastery)**:
  * **Tier 1 (`Blank Brass Chip` — Brass/Copper Nuggets + Redstone)**: Basic logic/math gates (`Add`, `Subtract`, `Multiply`, `Clamp`, `Abs`, `Modulo`, `Compare`, `Selector`, `Randomizer`, `Ramp / Charge Timer`, `Direction Combiner`, `Priority Arbiter`, `Signal Check`, `String Split`, `Debounce / Filter`, `Synchronizer`, `Signal Blocker`, `Multi-Stats`, optional `[Adv]` `Bit Mask / Unpack`), `Wave Generator` (Sine/Square/Sawtooth), Conditional / Rule Chip, Master Caution / Fault Latch Chip, Rate / ETA Gate, Weather/Astronomical Sensor, `Brass Chronometer` (3×3), `Resonance Tag` (3×3), Buttons, Micro-Levers/Sliders/Selectors/Pushbuttons, Micro-Dials/Bargraphs/Micro-Scope, Annunciator Lamps & Chimes, Brass Terminal Posts, Indicators, Label Plates, Wires, **Early-Game Gate Math Loops** (Makers Logic Locks, Modulo Window Harvesting, Dynamic Ore-Resonance Matching).
  * **Tier 2 (`Blank Electron Chip` — Electron Tubes / Brass Casings)**: Stateful gates (PID, Smoother, `Drift Blocker`, Timer), `Brass Control Mixer`, `Brass Curve / LUT Chip`, `Cam-Drum / Timeline Sequencer` (with Live Action Recorder), `Spline / Waypoint Track`, **`Harmonic Dynamo`** (Create-linked field bus + Pure Field charging), `Black-Box Logger`, `Brass Punchcards` (including Corrupted Punchcard Decoding) + bidirectional `Brass Card Deck` / `Carousel`, Sensors (GPS, Ranger + 3×3 Ultrasonic Rangefinder, Sculk, Accelerometer/Impact, Sublevel Proximity, Tag Sensor, Breach, `Entity & Spill Census`), Screens, Speakers (with Infrasound/Ultrasound bands, Subterranean Telegraph, Ultrasonic Bath, Resonant Shattering, Active Noise Cancellation & Mob Repeller), Pod Controller, Custom Seats, Full-Block Throttle/Slider, `Redstone Link Bridge`, `Bundled Bus Bridge`, `Computer Interface`, `Network Stock Link`, `Manifest / Recipe Chip`, `Wired Speed Regulator`, `Wired Stepper / Angle Controller`, `Wired Linear Controller`, `Wired Filter Coupler`, `Wired Stock Requester`, `Short-Range Keyed Wireless Transceiver`, Survival **`Brass Flywheel Gyro`**, `Wired Brass Winch`, Handheld Wireless Signal Radio, Handheld Brass Spectrum Analyzer, Handheld Brass Laser Designator, `Player Telemetry Link` & `Brass Transponder`, **Interdimensional Radio Relay**, **Harmonic Vaults**, **Harmonic Echoes (Out-of-Phase Mobs)**, **Salvaged Automaton Head & Replica Heads (plus Micro-Phased Sentinel & Self-Test Bounties)**.
  * **Tier 3 (`Blank Precision Chip` — Precision Mechanisms / Sturdy Sheets + Closed-Loop Crafting Challenges)**: Formula Gate ("E2-Lite"), **Precision Etcher** & **Resonant Calibrator** (2 core Tier 3 machines), **Editable & Nestable Etched Brass ICs** (with bounded depth limit & master `Enable` pin), **High-Density / Sequenced Macro Punchcards**, **Optical Brass Conduit** (Multi-Signal Passthrough Bus + `Batch Reader` / `Action Group Broadcaster`), **Precision Servo / Torque-Limited Clutch**, `Wired Articulated Arm`, `WireBlockReader`, Survival Linear & Vector Thrusters, **`Electromagnetic Docking Coupler`**, **`Wired Shipyard Glue Nozzle & Assembler`**, **Toolgun Precision Lens**, **Tactical `WireHUD` Lenses**, **Calibrated Holo-Projector Lenses**, and **Crown Jewels** (Turrets, Clockwork Drones, Resonant Structure Radar, Supply Drop Pods, Seismic Thumper + Resonant Veins, Lightning Harvester, Emergency Recall Anchor, **Warden Containment → 1×1 `Warden Heart Jar`**, and **The Harmonic Leviathan → `Phase-Shift Harness`**).

* **Creative/Admin vs. Survival Physics Packaging**: Raw `ApplyForce` & `ApplyAngForce` are 3×3 micro-chips; **Linear Thruster**, **Vector Thruster**, **Hoverball**, and **Keep Upright (Gyro)** are distinct visual blocks (with Survival-balanced fueled tiers for Linear and Vector Thrusters, plus a Create SU/RPM-powered Survival **`Brass Flywheel Gyro / Reaction Wheel`** for kinetic attitude stabilization).

* **Multiplayer Scoping, Diegetic Co-Op (`HeadID` Network Model) & FPS Safety**:
  * **Server Config Guardrails**: Toggles for `allowTargetingPlayers`, `enableWiredShipyardAssembler`, `enableRecursiveGlue`, max effect/target radius, recursive glue/assembly block & nearby-sublevel caps, force/torque clamps, and client-side per-player mute/particle/holo/screen budgets.
  * **The Automaton Head as Co-Op Anchor (`HeadID` UUID)**: Progression, lore milestones, completed **Self-Test Bounties**, and companion memory are scoped to a **`HeadID` (Network UUID)** generated when a **Salvaged Automaton Head** is first booted—keeping separate bases 100% isolated by default without forcing `/team` commands. Roommates opt into shared progression physically by wiring their `WireHUD` / `Player Telemetry Link` to the same base Automaton Head or stamping a **Replica Head** from it (inheriting the same `HeadID`). Separate bases can still trade individual discoveries via physical **Brass Punchcards**. *(Optional soft-hook for FTB Teams / vanilla scoreboard teams as a toggleable shortcut.)*
  * **Last-Head Recovery**: Store the player's active `HeadID` reference on their player data / `Player Telemetry Link` so crafting a fresh **Blank Automaton Chassis** and syncing it reconnects straight back to their existing `HeadID` if their last physical head is destroyed.
  * **Per-System Scoping**:
    * *Automaton Head Memory, Bounties & Breadcrumbs (`Per HeadID`)*: First-time reactions and completed bounties trigger once per `HeadID` and log to its shared Black-Box transcript, with a short per-head cooldown to prevent double-triggering when roommates explore together. Wiring two heads with *different* `HeadID`s together (directly or via Open-Band Radio) triggers a shared **Cross-`HeadID` Banter** dialogue pool.
    * *Black-Box Logger (`Split: Personal + HeadID`)*: Survival/telemetry events (near-death, Recall Anchor trips) remain per-player on their `Player Telemetry Link`; lore transcripts and anomaly bookmarks sync across everyone linked to the same `HeadID`.
    * *Wireless & Interdimensional Radios (`Keyed / Private by Default`)*: Scoped to a **Network Key** (configured via Sync Punchcard or `Configure` mode) so distant bases never cross-trigger Recall Anchors or hijack drones, with an optional **"Open Band"** toggle for intentional server-wide Pirate Radio play (unkeyed open-band transmitters can be triangulated via `Resonant Dish` + `Oscilloscope`).
    * *Resonant Ore 3D Grid (`World-Global`)* & *Harmonic Echoes (`World-Local`)*: Infinite 3D cell grid behaves like vanilla ore veins (roommates share depletion state locally; distant bases never overlap). Materialized Echoes become normal physical entities anyone nearby can fight.

---

## Recommended Model Tiers (Quota-Smart Selection Guide)

* **`[Helium]`** *(Standalone Gemini Helium — High)*: Fast, lowest-quota execution for well-defined patterns where the core SPI already exists (`ChipSlotModule` sensors/readouts, batching read-only capability adapters after the first template exists, simple blocks/items, JUnit 5 suites, Ponder scripts, and tag/checklist sweeps).
* **`[Orchestrator: Neon]`** *(Neon Planner + Helium Executor — Default Workhorse)*: Best balance of reasoning and token efficiency for multi-file gameplay blocks, custom `AbstractBrasswireScreen` GUIs, Create 6.0 kinetic/logistics bridges, audio/FX systems, worldgen, and custom entities. *(Using `Orchestrator (Neon)` instead of standalone `Neon` lets `Helium` run the file edits and Gradle builds for lower quota use; standalone `Neon` is fine for quick 1–2 file slices.)*
* **`[Orchestrator: Carbon]`** *(Carbon High Planner + Helium Executor — Heavy Surgery Only)*: Reserved for the ~15% high-risk architectural, 3D raycast/IK geometry, multi-block master/slave spanning, chunk-mesh/collision mimicry, remote camera rendering, anti-dupe sublevel grappling, and multi-phase physics/teleportation slices.
* **Split Tags (`[Orchestrator: X → Y]`)**: Start the first slice on `X` to lock in the shared base class/math, then drop to `Y` to stamp out the remaining variants cheaply.

---

## Public Modder API & Inter-Mod Compatibility Etiquette

* [ ] **Isolated Stable `api` Package (`create_brasswire.api`)** `[Orchestrator: Carbon]`:
  * Public immutable `PortType` (`NUMBER`, `VECTOR3`, `STRING`, `TARGET`, `ITEM_FILTER`, `LOG_BUFFER`, `ANY`), `WireValue`, `MatchSpec` (exact `ItemStack` vs. `TagKey<Item>` / NeoForge `Ingredient`), and `PortSpec` (id, display name, direction, type, optional 3D wire anchor offset).
* [ ] **NeoForge Capability-Based Wire Nodes (`IWireNode` / `BlockCapability`) & Writable Foreign `DataAttachment` Spine** `[Orchestrator: Carbon]` *(Core `BlockCapability`, `invalidateCapabilities` & `notifyNodeMoved` done; writable foreign `DataAttachment` + `onInputChanged` / `EntityCapability` hooks remain)*:
  * Expose `BlockCapability<IWireNode, @Nullable Direction>` (and optional `EntityCapability`) so external mods and third-party compat addons can register wireable blocks in `RegisterCapabilitiesEvent` without extending `AbstractWireBlockEntity`.
  * **Zero-Mixin Writable Foreign `BlockEntity` Storage (`AttachmentType<ForeignWireInputData>`)**: Store incoming `WireConnection`s on writable third-party `BlockEntity`s (e.g., *Create Propulsion* Thrusters/Vector Thrusters, *Aeronautics* Wheel Mounts/Suspension, Create Funnels/Chutes/Deployers) via NeoForge `1.21.1` `DataAttachment`s + a lightweight chunk-watch S2C wire-render sync packet—enabling direct Toolgun wiring onto third-party machines with 3D surface lugs, full Create Contraption/Schematic & Sable portability, zero extra adapter blocks, and disk persistence that survives even while a compat module is quarantined. *(Stateless non-`BlockEntity` blocks fall back to adjacent coupler chips.)*
  * Respect `level.invalidateCapabilities(pos)` when ports change dynamically.
  * Event-driven hooks: `IWireNode#onInputChanged(portId, value)` and `BrasswireAPI.pushOutput(Level, BlockPos, portId, value)`, plus `BrasswireAPI.notifyNodeMoved(oldPos, newPos)`.
* [ ] **Fault-Tolerant Cross-Mod Compat Hygiene (Zero-Crash Quarantine, Dormant Stubs & Join Notice)** `[Orchestrator: Carbon → Neon]`:
  * **Per-Module Runtime Circuit Breaker**: Guard every optional compat module's registration, capability resolution, `poll()`, and `onInputChanged()` against `LinkageError` / runtime API exceptions; on first fault, log one human-readable error and quarantine only that mod's bridge (zero 20 Hz log spam, zero world/pack crashes) alongside a server-config `disabledCompatModules` kill-switch list.
  * **Dormant Stub Nodes (`COMPAT OFFLINE` — No False Pruning)**: When a loaded block's namespace belongs to a quarantined or config-disabled compat mod, `LevelWireGraphHost` returns a lightweight **Dormant Stub `IWireNode`** rather than `null`—keeping existing wires physically attached (rendered dimmed/dashed) so builds auto-heal when patched, while still pruning wires normally if a player mines the block to air.
  * **Fail-Safe `0` Defaults & PID Freeze**: Dormant compat ports emit safe port defaults (`0` / empty) rather than holding stale pre-crash active signals, trigger downstream PID/integrator freeze (`hasAnyUnloadedOrDormantInput()`) so vehicles never wind up, and surface `COMPAT OFFLINE` badges on Goggles, `Trace`, and `WireScreen`s.
  * **Non-Nagging Join Notice & `/brasswire compat`**: Send at most one concise 1-line chat summary per client session on initial login when ≥1 installed optional integration is quarantined (never re-firing on Nether portals, dimension hops, or respawns; toggleable via client config `notifyDegradedCompatOnJoin = true`), paired with `/brasswire compat` for full module health details.
* [ ] **Extension Registries & Data Maps** `[Orchestrator: Neon]`:
  * `IToolgunLinkable` capability for external seats, turrets, or machines to opt into the Toolgun Linker mode.
  * NeoForge **Data Maps** (always `"replace": false`) for **Survival Thruster Fluid Fuels**, **Shipyard Glue Nozzle Fluids** (`#c:honey` → Honey Glue, `#c:slime` / `Liquid Slime` → Super Glue, plus per-block mB spray rates), and **FX Emitter** presets/allowlists, plus data-driven **Foreign-Block Wire Anchor Overrides** (`data/brasswire/anchors/*.json`) and **Automaton Self-Test Bounties** (`data/brasswire/bounties/*.json`), so modpacks can customize via datapacks and `/reload`.
* [ ] **Modpack & Inter-Mod Etiquette** `[Helium]`:
  * Maintain **`docs/INTEGRATIONS.md`** as the living per-mod catalog of all Vanilla, Create, Aeronautics/Sable, and third-party read-only & curated writable (`DataAttachment`) ports, status flags, and license guardrails.
  * Use standard `c:` common tags in all recipes (`c:ingots/brass`, `c:plates/iron`, etc.).
  * Mark all optional integrations as `type="optional"` in `neoforge.mods.toml`.
  * Support **Create Wrench**, **Create Clipboard** (`ClipboardCloneable`), **Create Engineer's Goggles** (`IHaveGoggleInformation`), **Create Schematicannon** (`ISpecialBlockItemRequirement`), and **Jade / WTHIT** live port tooltips.
  * Keep custom rendering on standard NeoForge render stages for **Iris / Embeddium / Flywheel** compatibility.

---

## Priority 0 — Pre-Implementation Architectural Review & Core Invariants (Audit Complete — Execute Before Priority 1)

> **Audit Baseline (`v0.4.3-alpha.1`):** `WireGraphEngine`, `GateRegistry` (55+ gates), `NodeAddr`/`WireConnection`, `NodeEdgeAnchor`, `ChipGridBakedModel`, `WireLevelRenderer`, `AbstractBrasswireScreen`, and pure-Java `core/` tests are already in place. Priority 0 focuses on closing the verified gaps below before Priority 1 feature work.

* [x] **1. Graph-First Simulation, Deterministic Order, Cycle Safety & Staggered Poll Scheduler**:
  * [x] Consolidate the remaining 8 individual `BlockEntityTicker`s (active button timers & polling sensors/bridges) into `LevelWireGraphHost` via `StaggeredPollScheduler` (active wake-ups + phase-staggered polling) and `NetworkSnapshotCache` (shared 1 snapshot/sec per storage network).
  * [x] Upgrade `WireGraphEngine#tick()` from FIFO `ArrayDeque` to deterministic topological ordering for dirty acyclic subgraphs while preserving existing 1-tick cycle deferral and strike-based scope throttling.
* [x] **2. Declarative Gate Registry** *(Verified in `GateRegistry` / `SimpleGateOp` — 55+ gates already registered declaratively; reserve dedicated classes for stateful/custom-UI blocks)*.
* [x] **3. Unified Addressing, Pure Relative-Offset Serialization, Block-Shift Hook, Schematicannon Survival & Span Limits**:
  * [x] `NodeAddr` / `WireConnection` route full blocks and 3×3 panel slots with **pure relative offsets** `(dx, dy, dz)` + `sourceSlot` + waypoints (zero global UUID registry).
  * [x] Exposed public `api/BrasswireAPI.notifyNodeMoved(level, oldPos, newPos)` + batch `notifyNodesMoved(level, map)` backed by `WireGraphEngine#notifyBlocksMoved` & `LevelWireGraphHost#notifyBlocksMoved`, shifting outgoing offsets and loaded reverse-index subscribers cleanly and keeping over-stretched wires attached as crimson/taut & inactive until returned within `maxLocalWireLength`.
  * [x] Fixed 3×3 host `rotate()` / `mirror()` slot remapping (`OffsetTransformUtil#findBeforeSurface`/`computeSlotRemap`/`remapSameBlockSourceSlots` + `AbstractWireBlockEntity#transform` + `WireGateBlockEntity#remapSlots`), fixed `ClipboardCloneable` to target the aimed 3×3 slot (`AbstractWireBlockEntity#resolveAimedSlot`), and added the zero-polling **pending connection buffer** (`WireGraphEngine#registerNodeWithGrace`, 600-tick grace window) for layer-by-layer Schematicannon printing *(Create `ISpecialBlockItemRequirement` will request Tier 1–3 Blank Chips once those substrate items are introduced)*.
* [x] **4. IC-Style Pin Rails, Full-Block 3D Brass Lugs & Micro-Chip Angular Pin Re-Sorting (Zero-Tick Runtime Cost)**:
  * [x] **Full 16×16 Blocks & Multi-Port Faceplates (`core/port/PinRailLayout`)**: Implemented discrete 3–4 lug/edge (`12`/`16` pins/face) layout with `2.5 px` corner keep-out zones, smart side selection + non-crossing edge sort, perimeter spillover with `1.5 px` perpendicular exit + `1 px`-staggered corner-wrap waypoints, and `+1.5 px` elevated bus overflow tiers (`PinRailLayout#lugPositions` feeds 3D lug meshes as full-block faceplates are built).
  * [x] **4×4px 3×3 Micro-Chips (`NodeEdgeAnchor`)**: Added optional `cornerKeepOut` to `PerimeterBox` and `NodeEdgeAnchor#sortAnchorsAngularly` (cyclic largest-gap angular re-sorting, zero per-tick cost) so wires fan out cleanly with zero "X" crossings.
* [x] **5. Split Rendering (Chunk-Baked + Flywheel Instancing), Remesh Fix & Frustum Culling**:
  * [x] Replaced `Block.UPDATE_ALL_IMMEDIATE` with `Block.UPDATE_CLIENTS` in `AbstractWireBlockEntity#refreshClientModel()`, added 48-block Sable-aware distance culling to `WireLevelRenderer#collectExistingAnchorsClient()`, cleaned NeoForge 21.1 `@EventBusSubscriber` warnings in `BrasswireClient`, and confirmed 3×3 chip bodies remain chunk-baked (`ChipGridBakedModel`) with world-space batched wire rendering *(Flywheel instancing & wide `getRenderBoundingBox()` apply as animated/spanning blocks are added)*.
* [x] **6. First-Class `WireValue` Tagged Struct, v17 `PortType` Palette, Chunk-Boundary Contract & Packet Hygiene**:
  * [x] Updated `PortType` to the locked-in v17 color palette (`Brass` = Number, `Cyan` = String, `Emerald` = Vec3, `Amber` = ItemFilter, `Crimson` = LogBuffer, `Violet` = Target, `Silver` = Any) and extended immutable `WireValue`, `PortSpec`, and `WireValueCodecs` (NBT + `StreamCodec` + `Codec`) with `TargetRef`, `MatchSpec` (`ITEM_FILTER`), and `LogBuffer` (64-entry immutable ring buffer with bounded packet decoding).
  * [x] Chunk-unload last-known-good state holding and `hasAnyUnloadedInput()` contract are wired in `WireGraphEngine` (Slice 4) *(append-only `LogBuffer` delta sync and screen/HUD `UNLOADED` styling will hook directly onto these primitives when `Black-Box Logger` and P1 screens are implemented)*.
* [x] **7. Pure-Java Core Package (`brasswire.core`) & Shared `SpaceTransform` Utility**:
  * [x] Pure-Java `core/` boundary enforced across all 16 headless JUnit 5 suites (`./gradlew test` runs in ~3s with zero Minecraft jar dependencies).
  * [x] Centralized world-space ↔ Sable/Aeronautics sublevel-space point & direction transforms into pure-Java `core/sable/SpaceTransform` + `SableHelper` (`getSpaceTransform`, `projectBetweenFrames`, `localDirToGlobal`, `globalDirToLocal`) and deduplicated cross-frame projection sites in `WiringToolItem` & `WireLevelRenderer`.

---

## Priority 1 — Polish Pack

* [x] **Chunk-Border Safety & Reactor Protection**:
  * [x] Guarded `AbstractWireBlockEntity.onChunkUnloaded()` vs `setRemoved()` (with `WireGraphEngine#unloadNode` deferring downstream evals so unloading chunks never falsely prune cross-border wires) and notify downstream subscribers on `onLoad()`.
  * [x] Froze time-integrating stateful gates (`pid_controller`, `smoother`, `timer_oscillator`, `delay_ticks`) while any wired input is in an unloaded chunk (no windup/drift or reload `dt` spike) and exposed `LinkValid` output on `pid_controller` for fail-safe reactor SCRAM logic *(future `Drift Blocker` / `Rate/ETA` gates will reuse `ctx.hasAnyUnloadedInput()`)*.

* [x] **Higher-Resolution Gate & Chip Textures**: Upgraded all 124 `textures/block/chip/*.png` sprites (`82` `gate_*.png`, `8` tintable `label_*.png`, and `34` module/dome/side faceplates) to original native `32×32` riveted-brass pixel art, updated `GateTextureCoverageTest` to enforce `>= 32×32` dimensions across every sprite, and visually verified in-world via headless Blockpilot.

* [x] **Non-Wireable 3×3 Chip Label Plates & Custom Port/Chip Labels**:
  * [x] Decorative label/icon plates (`create_brasswire:chip_label_plate` / `ChipSlotKind.LABEL_PLATE`) for empty 3×3 chip slots (zero wire ports / zero graph overhead; 8 original icon sprites via `LabelPlateIcon`, custom tint + hex/preset `LabelPlateScreen` & `LabelPlateConfigPayload`, aimed-slot Create Clipboard copy/paste, contraption rendering with zero tick cost, survival recipe, Jade/item docs, and texture/docs coverage tests).
  * [x] **Custom Chip/Slot Labels**: Every chip config screen (`GatePickerScreen`, `ButtonConfigScreen`, `ConstantValueScreen`, `RedstoneLinkScreen`, `VehicleSensorScreen`, `DisplayTargetScreen`, `WireScreenConfigScreen`, and `LabelPlateScreen`) supports an optional `Label` string surfaced via `getInspectTitle(slot)` in Engineer's Goggles / Jade and the Toolgun Inspector *(Trace Flowchart will consume the same `getInspectTitle(slot)` contract in Priority 2)*.

* [x] **RGB Upgrade on `WireIndicator` + Wireable RGB Lamp**:
  * [x] Native RGB (`Vector3 (0–255)`, 24-bit hex `Number`, and `#RRGGBB`/named `String`) via shared pure-Java `core/value/WireColor` on standalone `WireIndicatorBlockEntity`, 3×3 `WireGateBlockEntity` indicator slots, and `ContraptionWireNode` indicators (`WireColorTest` green).
  * [x] Full-block wireable **RGB Lamp / Navigation Beacon** (`create_brasswire:wire_rgb_lamp`) with original riveted brass-cage model/textures, live `Color` via `WireColor`, and `<= 2 Hz` rate-limited `Light` level (`0–15`), verified in headless Blockpilot alongside multi-chip 3×3 placement & wiring.

* [x] **Consolidated FX Emitter Chip (Particles, Trails & Tesla Arc) + Particle Browser** `[High FPS]`:
  * Single 3×3 configurable chip (`create_brasswire:fx_emitter`) with 3 modes:
    * [x] **Particles**: Wireable `Active`, `Rate`, `Target`, `Pos (Vec3)`, `Velocity (Vec3)`, `Color (RGB/Hex)`, `Size`, `Spread`, and `ParticleId (String)` via FPS-budgeted `ClientFxParticleEngine` (`fxRenderDistance`, `maxFxParticlesPerTick`).
    * [x] **Searchable Particle Browser GUI (`FxEmitterScreen`)**: Populated from `BuiltInRegistries.PARTICLE_TYPE` (18 curated survival-safe presets pinned at top; full modded list gated by Creative/OP or `fxAllowAllParticlesInSurvival`), with a **local-only `Preview` burst** button and safe handling of `SimpleParticleType` + RGB colored `dust` particles.
    * [x] **Trail**: Smooth glowing camera-facing ribbon behind moving Sable airships, contraptions, or tracked targets (`Active`, `Target`, `Color`, `Width`, `Lifetime`), rendered in `ClientFxRenderer` (`FxGeometry.TrailBuffer` + level-unload cleanup).
    * [x] **Tesla Arc**: Deterministic 20 Hz crackling electric bolt (`FxGeometry.generateTeslaArc`, 1–3 strands by `Intensity`) between `StartPos`/`EndPos` or a `Target`, rendered in `ClientFxRenderer`.

* [x] **Core Gate Additions (Pure-Java `WireGate` Ops)**:
  * [x] **Inline Port Constants**: Scrollable manually typed default constant overrides on every unwired input port inside `GatePickerScreen` (with v17 PortType color pips, mouse-wheel + `<`/`>` pagination unlocking >5-port gates, persistent `draftConstants` across scrolling, and 256-char string inputs).
  * [x] **PID Controller (Self-Diagnosing Brass Regulator — Superset)**:
    * [x] Retains full manual `Kp / Ki / Kd` tuning and inline port constants as the baseline, with unified `[Simple | Adv]` toggle in `AbstractBrasswireScreen` + `GatePickerScreen` (*Simple* exposing `Setpoint`, **Responsiveness** preset `Gentle/Balanced/Snappy`, live error bar, and **Auto-Tune**; *Advanced* exposing full `Kp / Ki / Kd`, `IntegralMax`, `Deadband`, `OutMin`/`OutMax`, `AutoTune`, and `Debug` port with amber `•` dot when non-default Advanced settings are active).
    * [x] **Live Physical Error Needle**: Diegetic 3D needle (`pid_error_needle.json` + `32×32` `pid_needle.png`) on `pid_controller` 3×3 slots (centered Emerald = locked, Brass Amber = tracking, pegged Crimson = saturated) GPU-instanced via Flywheel 1.0 (`PidNeedleVisual`) with automatic `WireGateNeedleRenderer` BER fallback.
    * [x] **Single-Wire `Debug` Output**: Emits `Vec3(Setpoint, Process, Output)` directly from `pid_controller` ready for `WireScreen` Oscilloscope Mode with one wire.
    * [x] **Optional Step-Test / Auto-Tune Trigger**: Pure-Java open-loop step-test (`PidControllerMath`) triggered via `AutoTune` port or server-validated `PidAutoTunePayload` GUI button briefly nudges output once, measures the plant response curve, and offers 1-click **Use Gains** (with chunk-unload/reset abort, world-load volatile reset & `PidControllerTest`).
  * [x] **Quaternion / Shortest-Arc Rotation Gate(s)**: Gimbal-lock-free shortest-arc rotation deltas (`quat_angle_delta`, `vec_rotate_angles`, `quat_slerp`) backed by shared pure-Java `OrientationMath.Quat` / `shortestArcDelta` / `slerp`.
  * [x] **Coordinate Transform Gates (`World ↔ Local`)**: `world_to_local` and `local_to_world` convert world `TargetPos` into ship-local `(Right, Up, Forward)` offsets and vice versa using `OriginPos` + `(Pitch, Yaw, Roll)` in exact agreement with `SpaceTransform`.
  * [x] **Aviation & Signal-Conditioning Gates** *(Declarative Registry)*:
    * [x] **`Wave Generator` Chip (`wave_generator`)**: Selectable **Sine (`0`)**, **Square (`1`)**, and **Sawtooth (`2`)** waveforms with wire inputs `Frequency`, `Amplitude`, `Phase`, `Offset`, `Run`, `Reset` → `Out`, `PhaseDeg`, plus chunk-unload phase freeze (supports 180° Active Noise Cancellation).
    * [x] **`Drift Blocker` Chip (`drift_blocker`)**: High-pass filter (`In`, `Alpha`, `Reset` → `Out`, `Baseline`) stripping slow DC baseline drift while passing sudden changes, decaying cleanly to `0` CPU sleep and freezing across unloaded chunks.
    * [x] **Conditional / Rule Chip (`conditional_rule`)**: Single-slot rule `IF In [Op: 0:>, 1:>=, 2:<, 3:<=, 4:==, 5:!=] Target → Out (0/1)` with optional `Hysteresis` deadband and `==`/`!=` String matching.
    * [x] **Master Caution / Fault Latch Chip (`fault_latch`)**: 8 fault inputs (`F0`..`F7`) + 16-bit `MaskIn`, rising-edge `Acknowledge` silence button, optional `Reset` (enables latched mode when wired; live self-clearing mode otherwise) → `FaultMask`, `UnackedAlarm`, `AnyFault`.
    * [x] **Rate / Derivative & ETA Gate (`rate_eta`)**: Watches `Value` / `Max` / `Alpha` → smoothed `RatePerSec`, `RatePerMin`, `TimeToEmpty`, `TimeToFull`, and rolling `DutyCycle (0.0–1.0)` with chunk-unload freeze and sleep when idle.
    * [x] **Range Remapper (`remap`)**: Upgraded with optional `Clamp` port alongside `Value`, `InMin`, `InMax`, `OutMin`, `OutMax`.
    * [x] **Hysteresis (`hysteresis`)**: Schmitt trigger (`Value`, `HighThreshold`, `LowThreshold`, `Reset` → `Out`).
    * [x] **Slew / Rate Limiter (`smoother`)**: Already registered (`Target`, `Rate` units/sec → `Out`) with chunk-unload freeze.
    * [x] **Low-Pass Filter (`low_pass`)**: Single-parameter exponential moving average (`In`, `Alpha`, `Reset` → `Out`) with convergence sleep and chunk-unload freeze.
    * [x] **Deadzone & Expo Curve (`deadzone_expo`)**: Center `Deadzone` + `Expo` curve preserving `-1..+1` endpoints cleanly.
    * [x] **Edge Detector (`edge_detector`)** & **Toggle / SR Latch (`toggle_ff`, `sr_latch`)**: Already registered with `Rising`/`Falling`/`Changed` pulses and dedicated `Reset` ports.
  * [x] **Formula / Expression Gate ("E2-Lite")**:
    * [x] Pure-Java safe 1-line expression engine (`FormulaEvaluator`) & `formula` gate (`Expr`, `A, B, C, D` → `Out`, `Valid`, `Error`) supporting math, degree trig, vector math/components (`.x/.y/.z/.len`), ternary/logic, `NaN`/`Infinity`/div-by-0 sanitization, AST caching, and `FormulaAndFormatTest` + `32×32` `gate_formula.png`.
    * [x] Inline **`?` Cheat-Sheet, 5 clickable 1-click presets & Live Preview** in `GatePickerScreen` (verified in headless Blockpilot).
  * [x] **String Formatter Gate (`StringFormat`)**:
    * [x] Pure-Java `RichStringFormatter` powering the upgraded `format` gate (`Template`, `A, B, C, D` → `Out`) with `{0:0.1f}`, `{1:03d}`, `{2:+0.1f}`, `{3:0.1%}`, `{0:06X}`, `{0:vec1}`, `{0:upper/lower}`, brace escapes, malformed-spec safety, and `FormulaAndFormatTest`.
    * [x] Inline **`?` Help Popover, 5 clickable 1-click example templates & Live Preview** in `GatePickerScreen`.
  * [x] **Multiplexer (`Mux`) & Sample-and-Hold (`HoldValue`) Gates**: `mux2`, `mux4`, `mux8`, and `demux` route any `WireValue` type (including `TARGET_REF` camera feeds), and `hold_value` snapshots any value on a rising `Hold` edge with live `Track` pass-through, `Held` indicator, and `Reset`.

* [ ] **Pure-Java Unit Tests (`./gradlew test`)** `[Helium]`:
  * Add fast JUnit test suites alongside `GateTextureCoverageTest` covering the **Harmonic Dynamo field equation**, **Formula Gate & Ledger parser** (divide-by-zero, `NaN`, malformed syntax, DFS `#CYCLE!` detection), **String Formatter**, **Rate/ETA math**, **Wave Generator & Drift Blocker math**, **Quaternion / Coordinate Transform math**, **Signal-Conditioning, Conditional Rule, & Fault Latch gates**, **IC pinout spillover / angular sorting**, **sub-grid rotation/mirroring**, **Resonance Cell hashing**, and **graph cycle-breaking / thermal-trip logic**.

---

## Priority 2 — Multi-Mode Brass Toolgun

Tunnel-proof control scheme (zero custom keybinds): **Plain Right-click (on block)** executes the active mode and suppresses the target block's native GUI across *all* modes via `Item#onItemUseFirst`; **Short-Press `Shift + Right-click` (anywhere)** opens the condensed **6-Sector Radial Mode Wheel** (`Wire`, `Chip Placer`, `Chip Browser`, `Configure`, `Utility`, `Settings`); **Plain Scroll (`Wire` mode over wireable block)** cycles inline ports (blocking hotbar swap; two-column `SplitPortPickerScreen` opt-in via client config); **`Shift + Scroll`** cycles pinned favorite chips sorted Tier → A-Z (`Chip Placer`) or the 9 `Utility` sub-modes (`Trace`, `Tidy`, `Conceal`, `Copy/Paste`, `Duplicator`, `Label Tool`, `Ruler`, `Mass Inspector`, `Linker`).

* [x] **Dedicated `Configure` Mode (Radial Wheel) & Tunnel-Proof Controls**:
  * Plain Right-click on any Brasswire block or targeted 3×3 micro-module (including buttons) opens its config GUI directly via `AbstractWireBlock#onToolgunConfigure` without putting the Toolgun away, while `WiringToolItem#onItemUseFirst` suppresses foreign non-Brasswire block GUIs across all modes. Empty hand / Create Wrench remain supported as standard fallbacks.
  * Short-press `Shift + Right-click` opens the 6-sector `ToolgunRadialScreen` (`ToolgunMode`, `RadialWheelMath`, `ToolgunGestureState`, `ClientToolgunInput`); plain scroll cycles ports in `Wire` mode; `Shift + Scroll` cycles Tier → A-Z favorites (`Chip Placer`) or the 9 `Utility` sub-modes; `Shift + Left-click` unwires/pops waypoints cleanly without breaking blocks (`ToolgunCoreTest` passing).

* [x] **Configurable Diegetic Toolgun Screen (3D Toolgun CRT — Always-On Mode Header + User-Selectable Views)** (`ToolgunItemRenderer` / `ToolgunCrtLayout` / `ToolgunScreenView` / `WiringToolConfigScreen`):
  * **True 3D Held-Model CRT Display**: Rendered directly onto the riveted brass `top_crt_screen` face of the 3D Brass Toolgun model itself (first-person, third-person, and item frames) with clean dark-phosphor glass and tuned first-person readability; the optional 2D lower-right mirror is hidden by default (`BrasswireConfig.CLIENT.toolgunHudMirror = false`).
  * **Persistent Mode Readout**: Always displays the active mode (`WIRE`, `PLACER`, `CONFIG`, `TRACE`, `CONCEAL`, `TIDY`, `COPY`, `UTILITY`), optical `[LENS]` badge when upgraded, and quick context (selected chip, wire color swatch, copied board, ruler distance, linked target).
  * **Selectable Main Screen Views** (configured directly in `WiringToolConfigScreen`):
    * **Context / Diagnostics View (Default)**: Live mode/wire/utility status, color swatch, and aimed node live readout.
    * **Chip Magazine View**: Live loaded counts for **Tier 1 / Tier 2 / Tier 3 Blank Chips**, toggleable between **Bar Graphs** and **Numeric Counts**.
    * **Wireless Telemetry Monitor**: Displays 4 live variable channels with user-selectable display styles (**Numeric**, **Bargraph**, **Status Lamp**, **Text**) — currently fed from inspected chips and ready to pair directly with Priority 3/4 Wireless Telemetry Transceivers.
    * **Pocket Oscilloscope & Spectrum Sniffer View (Tier 3 Precision Lens Upgrade)**: Real-time 36-sample auto-scaling glowing vector waveform trace (`OscilloscopeBuffer`, zero per-tick allocations) plus a 5 Hz cached 8-point compass **Spectrum Sniffer** reporting distance and bearing to the nearest active Brasswire node.

* [x] **Toolgun Precision Lens (Tier 3 Upgrade)** (`ModItems.PRECISION_LENS` / `PrecisionLensItem` / `ModDataComponents.PRECISION_LENS_INSTALLED` / `ToolgunReachMath`):
  * Craftable Tier 3 upgrade with original 32×32 optical texture, JEI/tooltip docs, and server-authoritative installation (right-click onto the Toolgun in inventory or click `Install Precision Lens` in Toolgun Settings; removable at any time without losing magazine or settings).
  * Unlocks **X-Ray Concealed-Wire Trace** (toggleable through-walls concealed-wire render pass in `WireLevelRenderer` Pass 3), **Pocket Oscilloscope & Spectrum Sniffer** view, and **Extended Wiring Range (2×)** across Toolgun reach and max wire span length (`ToolgunScreenAndLensTest` passing).

* [x] **Hybrid Tiered Blank Chip Magazine & `Chip Placer` Mode**:
  * **Three Tiered Blank Substrates**: Implemented stackable `blank_brass_chip` (Tier 1), `blank_electron_chip` (Tier 2), and `blank_precision_chip` (Tier 3) with original 32×32 textures, item models, survival recipes, JEI/tooltip docs, and pure-Java `ChipTier` / `ChipCatalog` mapping every 3×3 micro-module (`WireScreen` & `WireRgbLamp` remain standard crafted blocks).
  * **Internal Magazine (`ItemContainerContents`)**: Implemented `ModDataComponents.TOOL_MAGAZINE` (`ToolgunMagazine`, `ToolgunMagazinePayload` v13) holding 3×64 per tier (192×T1, 192×T2, 192×T3) plus 3 overflow slots for stashing preserved/configured chips, alongside standard hand placement.
  * **Wiremod-Style Browser**: Added `ToolgunMode.CHIP_PLACER` + `CHIP_BROWSER` on the Radial Wheel and `ChipBrowserScreen` with live search, category tabs, Tier (`T1 -> T2 -> T3`) → Alphabetical sorting + Tier filter pill, real 32×32 faceplate sprites, Survival tier stock dimming, pinned Favorites row, overflow `[Take]`/`[Wipe]`, and `Shift + Scroll` favorites cycling.
  * **Smart Reclaim vs. Preserve Split**:
    * *Stateless / Default Chips*: `Shift + Left-click` in `Chip Placer` mode (`ChipPlacerHandler` / `ToolgunReclaimPayload` / `ChipStatePolicy`) removes the aimed chip and auto-reclaims 1 Blank Chip of its tier straight into the Toolgun magazine (falling back to inventory).
    * *Stateful / Configured Chips*: Labeled or configured chips (custom constants/formulas, non-zero Constant chips, custom Buttons/Label Plates/FX Emitters/Redstone Bridges) drop with versioned `ModDataComponents.SAVED_CHIP_CONFIG` (`SavedChipData`) intact and restore automatically on re-placement; overflow `[Wipe]` converts preserved chips back into Blank Chips.
  * **Schematicannon Synergy**: Implemented Create 6.0 `SpecialBlockItemRequirement` on `AbstractWireBlock` (with full-panel override on `WireScreenBlock`) so Create's Schematicannon aggregates all occupied 3×3 slots into Tier 1 / Tier 2 / Tier 3 Blank Chip requirements.

* [x] **Wire Mode, Inline Scroll Selection, 3D Conduit Elbows & Opt-In Split-Column Port Picker**:
  * Plain scrollwheel cycles inline ports over any wireable block in `Wire` mode (blocking hotbar swap), while the two-column `SplitPortPickerScreen` (`Inputs` left, `Outputs` right, live `LiveInspectState` values, v17 badges) remains available via client config `ui.useSplitPortPicker`.
  * Added Create-style 3D **brass conduit elbows + threaded compression collars** and inline clamps at wire waypoints (`WireElbowMath` + `WireLevelRenderer`), plus disabled walking view-bobbing exclusively for the held Brass Toolgun (`ToolgunItemRenderer.cancelViewBob`).
  * **Progressive Port Filtering & Type-Safe Highlighting**: Shares per-node `[Simple | Adv]` state (`AbstractBrasswireScreen.nodeAdvMemoryKey`) and dims incompatible outputs while dragging an active wire (`PortPickerModel` + `PortPickerAndWireHitTest`).

* [x] **In-World 3×3 Gap Chip Labels & Unified 3×3 Analog Redstone Bridge**:
  * Added distance- & budget-culled (`chipLabelRenderDistance = 14`, `maxRenderedChipLabelsPerFrame = 128`) 1-line in-world chip nameplates raised at `2.02/16` in the 3×3 grid gaps (`ChipLabelLayout` + `ChipLabelRenderer`, `ChipLabelLayoutTest`).
  * Unified **Analog Redstone Bridge** onto the shared 3×3 `WireGateBlock` (`ChipSlotKind.REDSTONE_BRIDGE`), supporting **strongest-signal-wins** (`Math.max`) multi-bridge aggregation and configurable board-relative Input/Output Redstone sides (`RedstoneSideConfig` + `RedstoneBridgeScreen`, `RedstoneSideConfigTest`).

* [x] **Live Network Flowchart (`Trace / Inspect` Utility Sub-Mode — Toolgun Screen UI)**:
  * **Interactive Schematic View**: `TraceFlowchartScreen` opens on plain Right-click in `Utility → Trace`, with click-to-recenter, drag-to-pan, and Center reset.
  * **Bounded Subgraph & Auto-Layout**: Pure-Java `TraceFlowchartLayout` (`TraceFlowchartTest`) running a balanced bidirectional BFS (`3` hops upstream / `3` hops downstream, hard-capped at `28` nodes with `[+N]` truncation badges), crossing-minimized left-to-right columns (`-3..0..+3`), and dashed curved back-edges underneath for feedback cycles.
  * **Smart Block Naming (Adjacent Context)**: `TraceSessionManager` resolves custom `Label` first, enriches unconfigured bridges/sensors with adjacent supporting block names, and attaches relative distance & cardinal direction `(8m N)` subtitles.
  * **Live Dynamic Values (Zero Idle Cost)**: `TraceSessionManager` tracks active sessions only while the UI is open (`TraceSubscribePayload` / `TraceTopologyPayload` / `TraceDeltaPayload` protocol v14), streaming 5 Hz delta-only updates for changed values/flags and tearing down immediately on screen close, logout, dimension change, or walking out of range.
  * **Debugging Perks**: v17 type-colored curves with live value pills, pulsing through-walls **In-World Ping** beacon (`ClientTraceState` + `WireLevelRenderer` Pass 3), and `[Simple | Adv]` toggle (*Advanced* reveals `srcPort->inPort` names, `Hz`, `CYC`/`THR`/`OFF`/`SUB` flags, and world coords; remote `Brass Terminal Post` breaker toggling will hook directly onto this screen once Terminal Posts are added).

* [x] **Wire Color-Coding (Toolgun & Dye)**: Pick wire insulation colors (presets + custom hex) directly in Toolgun Settings or hold offhand dye when wiring, OR right-click any existing hanging wire span (via shared 3D ray-to-polyline `WireRayHitTest` / `WireLevelRenderer.pickAimedWire`) or wired chip slot with any Vanilla dye (`DyeWirePayload` + `AbstractWireBlockEntity#recolorConnections`) to recolor cables in-place.

* [x] **Settings Copy-Paste (`Utility → Copy/Paste` — Non-Create Fallback for `ClipboardCloneable`)**: Copies and pastes chip configs (`GateId`, inline port constants, `Label`, `Formula`, `Color`, Button/Label Plate/FX/Redstone settings) via `ModDataComponents.COPIED_CHIP_CONFIG` onto matching components while preserving existing wire connections (`AbstractWireBlockEntity#createCopyableChipData` / `WireGateBlockEntity#applyCopiedChipData`).

* [x] **Wire Restyler / Debugger & Automatic Wire Cleanup** (`ToolgunUtilityPayload` protocol v15):
  * **Conceal / Reveal & Bulk Clear (`Utility → Conceal`)**: Right-click hides/reveals aimed wire spans or whole-block wires (translucent tool/goggles guides via `WireLevelRenderer`), and `Shift + Left-click` bulk-clears incoming wires.
  * **Dress / Tidy Mode & Restyle (`Utility → Tidy`)**: Right-click runs pure-Java bounded 3D Manhattan/A* `WireTidyRouter` (`WireTidyAndOverrideTest`) to bake 90° surface-hugging conduit corner waypoints with parallel braiding (or a clean 2-bend L-path fallback with action-bar notice) and `sag = 0`; `Shift + Left-click` restyles aimed wires to the Toolgun's current thickness, sag, and custom color.
  * **Upstream/Downstream Chain Highlight**: Holding `Shift` while aiming at any Brasswire chip in `Trace` sub-mode highlights its loaded upstream signal chain in Cyan (`#38BDF8`) and downstream consumers in Emerald (`#22C55E`) purely client-side (`WireLevelRenderer#computeClientSignalChains`, zero server packets).
  * **Signal Override ("Force Value")**: Transient zero-idle-cost port override map in `WireGraphEngine#setPortOverride` / `clearPortOverride` surfaced directly in `TraceFlowchartScreen`'s Advanced footer (`Force` / `Clear` + `OVR` badge) so players can spoof outputs live to bench-test PID loops and sequences safely.

* [x] **Entity / Seat / Sublevel Linker** (`ToolgunMode.UTILITY` → `LINKER` + `IToolgunLinkable` public API) — click any entity (including non-living Create `SeatEntity`/contraptions via client entity ray-pick), Create `SeatBlock`, Sable sublevel, or world block to capture a versioned `TargetRef` (`ModDataComponents.LINKED_TARGET`) and bind it onto any `IToolgunLinkable` Brasswire chip (`Constant Value` `Out1`, `FX Emitter` default target, and future Pod Controller / Census / ApplyForce chips).

* [x] **Measuring Stick / Ruler** (`ToolgunMode.UTILITY` → `RULER` + `ToolgunRulerMath` / `ModDataComponents.RULER_STATE`) — click two Sable-projected points for exact distance, `(dX, dY, dZ)` delta vector, and Minecraft pitch/yaw with a live 3D sky-blue laser beam + brass endpoint pins in `WireLevelRenderer` Pass 3; `Shift + Left-click` any `Constant Value` chip pastes `Out1 = Delta`, `Out2 = Distance`, `Out3 = (Pitch, Yaw, 0)` directly.

* [x] **Mass Center / Total Mass Inspector** (`ToolgunMode.UTILITY` → `MASS_INSPECTOR` + `MassInspectionMath` / `MassInspectorOverlayPayload`) — point at any Sable sublevel (or main-world block) to sample block-weighted Center of Mass, total mass, and principal inertia `(Ixx, Iyy, Izz)` (capped at 4,096 blocks with uniform-cuboid fallback for giant airships) and display a timed 3D X-ray RGB CoM crosshair + sublevel bounds outline.

* [x] **Circuit Duplicator** (`ToolgunMode.UTILITY` → `DUPLICATOR` + `CircuitDuplicatorMath` / `ModDataComponents.COPIED_CIRCUIT_BOARD`) — `Shift + Left-click` copies an entire 3×3 `WireGateBlock` face including all occupied chip configs and internal same-block jumpers (`sourceOffset == ZERO`, stripping external world wires); plain Right-click atomically draws required Tier 1/2/3 Blank Chips from the Toolgun magazine first, then main inventory, and stamps the board cleanly.

* [x] **Label Tool** (`ToolgunMode.UTILITY` → `LABEL_TOOL` + `QuickLabelScreen` / `OpenLabelEditorPayload`) — click any empty 3×3 cell or surface to stamp a new `Label Plate` (1 Tier 1 Blank Chip) and open `LabelPlateScreen`, or click any occupied Brasswire chip to open the minimal 1-click `QuickLabelScreen` custom label editor.

---

## Priority 2.5 — Core Spine Hardening & Priority 3 Pre-Flight Refactor (Execute Immediately Before Priority 3)

> **Why Now (`v0.5.0-alpha.2+` Architectural Audit):** Priority 3–5 triples the mod's surface area (~25 new 3×3 panel modules, passive foreign-block capability adapters, `Harmonic Dynamo` + `Oscilloscope` loops, and `LogBuffer` streams). Unifying `RedstoneBridge` onto `WireGateBlock` pushed `WireGateBlockEntity.java` to ~1,960 lines, and auditing the core spine uncovered a >64-source server sweep crash, a 5 Hz full-NBT / subchunk-remesh amplification loop, flat client-registry frame scans, and `AbstractWireBlockEntity`-only assumptions blocking foreign capabilities. Complete these 6 small, self-contained slices (`~1–6 files` each, committing after every green slice) before starting Priority 3 content.

* [x] **Slice 2.5-A — Fix `WireGraphEngine` >64-Source `sweepCursor` Crash & Align Pinned Dependencies** *(~3–4 files)*:
  * **Reproduce First:** Write a failing JUnit 5 test in `WireGraphEngineTest` registering >64 distinct source `NodeAddr`s in `reverseIndex`, running `sweepStaleEntries(64)` (leaving `sweepCursor` mid-iteration), mutating a wire/node registration, and running `sweepStaleEntries(64)` again to reproduce `ConcurrentModificationException`.
  * **Fix:** Replace the cross-tick open `HashMap` iterator (`sweepCursor`) in `WireGraphEngine` with a mutation-safe key snapshot or rolling cursor (and bound `explicitlyRemovedSources` lifecycle so broken coordinates don't accumulate unboundedly). Fix stale `2x2` Javadoc in `NodeAddr`.
  * **Dependency Pin & Harness Parity (`gradle.properties` + `build.gradle`):** Pin `sable-companion` to exact `${sable_companion_version}` instead of floating `[1.6.0,)`, record `# last-known-good:` comments in `gradle.properties`, and bump `neo_version=21.1.248` so unit builds and Blockpilot `1.13.1` client verification run against the identical NeoForge patch.

* [x] **Slice 2.5-B — Decouple Disk Persistence (`setChanged`) from 5 Hz Full-NBT Packets & Subchunk Remeshes** *(~3–5 files)*:
  * **Server Sync Split:** Change `LevelWireGraphHost#markNodeChanged` / `AbstractWireBlockEntity#onGraphOutputsUpdated` to mark disk persistence dirty (`setChanged()`) **without** calling `syncVisualThrottled()`. Trigger `syncVisualThrottled()` / `syncToClientsImmediate()` strictly when client-visible state actually changes (`SlotVisual`, quantized 16-bin PID needle / saturation / tune state, button/indicator/redstone visual state, `WireScreen` snapshot, `FxEmitter` snapshot, or wire connections).
  * **Lean Client Update Tags (`getUpdateTag`):** Omit server-only runtime payloads (`GateState` delay ring buffers, `CachedInputs`, non-visual `Outputs`, and upcoming `LogBuffer`s) from `getUpdateTag()` while keeping full disk NBT in `saveAdditional()`.
  * **Client `SlotVisual[9]` Remesh Diff:** Cache the last-applied `SlotVisual[]` on the client in `AbstractWireBlockEntity`; inside `onDataPacket` / `handleUpdateTag`, only invoke `requestModelDataUpdate()` + `Block.UPDATE_CLIENTS` chunk remeshing when `SlotVisual` sprites or tints actually changed.

* [x] **Slice 2.5-C — Chunk-Bucketed `ClientWireRegistry` Spatial Culling (`WireLevelRenderer` + `ChipLabelRenderer`)** *(~3–4 files)*:
  * Upgrade `ClientWireRegistry` from a flat per-level `Set<BlockPos>` to a chunk-bucketed spatial index (`ChunkPos.asLong` → positions, plus active Sable sublevel plot buckets) with pure-Java chunk-radius helper math + JUnit coverage.
  * Update `WireLevelRenderer` (`wireVisualCutoff + maxLocalWireLength` radius) and `ChipLabelRenderer` (`chipLabelRenderDistance` radius) to iterate only candidate nearby chunks + loaded Sable sublevels instead of scanning every loaded Brasswire node across the dimension on every render frame.

* [x] **Slice 2.5-D — Polymorphic `ChipSlotModule` SPI (`WireGateBlockEntity` De-Monolith) & Generic `ModuleConfigPayload`** *(~5–6 files)*:
  * Extract `WireGateBlockEntity.ChipSlot`'s 6 union branches (`GATE`, `CONSTANT`, `BUTTON`, `INDICATOR`, `LABEL_PLATE`, `REDSTONE_BRIDGE`) into clean, self-contained `ChipSlotModule` implementations (~100–250 LOC each) hosted by `WireGateBlockEntity` (`create_brasswire:wire_gate`), keeping existing `"Slots"` NBT, `SavedChipData`, `CircuitBlueprintData`, and `ClipboardCloneable` 100% backwards-compatible.
  * Add one reusable, server-validated `ModuleConfigPayload(BlockPos pos, int slot, String moduleId, CompoundTag config)` (with Sable-aware reach, permission, and per-module schema validation) so Priority 3–5 modules don't proliferate dozens of boilerplate `*ConfigPayload` classes in `ModNetworking`.

* [x] **Slice 2.5-E — Universal 3×3 Panel Mixing (`FX Emitter` / Sensor Modules) & Shared World/Contraption Execution** *(~5–6 files)*:
  * Allow `FX Emitter` (and upcoming Priority 3–5 3×3 modules: `Micro-Controls`, `Mini-Readouts`, `Black-Box Logger`, `Manifest Chip`, `Brass Terminal Post`, `WireBlockReader`, `Redstone Link Bridge`, `RAM/ROM`, sensors) to flash onto empty cells of any `WireGateBlock` 3×3 board alongside gates, buttons, and redstone bridges (updating `ChipPlacerHandler` and keeping legacy standalone blocks like `create_brasswire:fx_emitter` and `create_brasswire:redstone_bridge` loading safely for existing worlds; reserve separate `Block`s strictly for hardware needing distinct MC/Create block hooks like `WireDisplaySource`/`Target`, `WireLogisticsBridge`, and full-block machines).
  * Drive `ContraptionWireNode` / `ContraptionWireGraphHost` directly through the shared `ChipSlotModule` behaviors (closing the `FX Emitter` / `WireRgbLamp` contraption parity gap) so new 3×3 modules automatically work on moving Create contraptions without writing duplicate NBT/evaluation classes.

* [x] **Slice 2.5-F — Public `IWireNode` `BlockCapability` (`create_brasswire.api`) & Subscription-Driven Foreign Polling Spine** *(~4–6 files — directly unlocks Priority 3)*:
  * Define public `create_brasswire.api` contracts (`IWireNode` / `BrasswireCapabilities.WIRE_NODE` `BlockCapability<IWireNode, @Nullable Direction>`) and register `AbstractWireBlockEntity` onto it, respecting `level.invalidateCapabilities(pos)` when dynamic ports change.
  * Generalize `LevelWireGraphHost`, `WiringToolItem`, `WireLevelRenderer`, `BrasswireHudOverlay`, `LiveInspectState`, and `TraceSessionManager` to resolve endpoints through `BrasswireCapabilities.WIRE_NODE` (supporting both `BlockEntity`-backed blocks and stateless non-`BlockEntity` blocks like Levers, Cauldrons, and Chiseled Bookshelves) instead of hardcoding `instanceof AbstractWireBlockEntity`.
  * **Zero-Waste Subscription-Driven Polling:** Hook `WireGraphEngine`'s `reverseIndex` subscriber transitions (`0 → 1` and `1 → 0`) into `LevelWireGraphHost` so passive foreign capability sources auto-register in `StaggeredPollScheduler` *only* while ≥1 active wire subscribes to them (caching last-polled port `WireValue`s and firing `notifyOutputsChanged` strictly on delta) and sleep at `0` cost when unwired.

---

## Priority 3 — Cockpit, Seats, Screens, Controls, Dynamo, Punchcards, Black-Box Logger, Articulated Arm, Tier 3 Crafting & Create Bridges Pack

> **Ordering Note:** Within each Priority, unchecked items are grouped by recommended model tier (`[Helium]` → `[Orchestrator: Neon]` → `[Orchestrator: Carbon]`) to minimize model switching unless a hard dependency requires an earlier item first.

* [x] **Direct Foreign Block Adapters (Capability-Based — No Mixins)** `[Orchestrator: Neon → Helium]` *(`Orchestrator: Neon` for Slice 1 base adapter & Create 6.0 `javap` signatures; `Helium` to batch remaining Vanilla/Create read-only adapters)*:
  * Register read-only `IWireNode` capabilities via NeoForge `RegisterCapabilitiesEvent` so players can wire common Vanilla, generic modded, and Create blocks directly with the Brass Toolgun without needing a `WireBlockReader`:
    * **Universal NeoForge Capabilities (Generic Mod Support)**:
      * `Capabilities.EnergyStorage.BLOCK` (FE): `Energy`, `MaxEnergy`, `FillRatio (0.0–1.0)`.
      * `Capabilities.FluidHandler.BLOCK`: `FluidId (String)`, `Amount`, `Capacity`, `FillRatio (0.0–1.0)`.
      * `Capabilities.ItemHandler.BLOCK`: `FillRatio (0.0–1.0)`, `TotalItems`, `EmptySlots`, plus optional `FilterItemId (String)` / `ItemFilter` watchdog.
    * **Vanilla 1.21.1 Read-Only Adapters (`event.registerBlock` / `event.registerBlockEntity`)**:
      * **Redstone Controls**: Lever, Buttons, Pressure Plates, Comparator (`Powered`, `Power (0–15)`, `Normalized (0.0–1.0)`).
      * **Crafter**: `FilledSlots (0–9)`, `DisabledSlots (0–9)`, `OccupiedMask (9-bit int)`, `Triggered (0/1)`.
      * **Sculk & Calibrated Sculk Sensor**: `LastVibrationFreq (0–15)`, `Active (0/1)` (pairs natively with Brasswire analog redstone to dynamically re-tune Calibrated Sculk frequency filters).
      * **Chiseled Bookshelf**: `LastInteractedSlot (0–5)`, `BookCount (0–6)`, `OccupiedMask (6-bit int)`.
      * **Jukebox**: `Playing (0/1)`, `TrackId (String)`, `TicksPlaying (Number)`.
      * **Lectern**: `Page (Number)`, `TotalPages (Number)`, `BookTitle (String)`, `HasBook (0/1)` (turns written books into diegetic cockpit checklists/mode-selectors).
      * **Furnace / Blast Furnace / Smoker**: `BurnTime (Seconds)`, `CookProgress (0.0–1.0)`, `Lit (0/1)`.
      * **Brewing Stand**: `BrewProgress (0.0–1.0)`, `Fuel (0–20)`, `Active (0/1)`.
      * **Beacon**: `Tier (0–4)`, `PrimaryEffect (String)`, `SecondaryEffect (String)`, `Active (0/1)`.
      * **Beehive / Bee Nest**: `HoneyLevel (0–5)`, `BeeCount (0–3)`, `IsSedated (0/1)`.
      * **Trial Spawner & Vault (1.21)**: `State (String)`, `Ominous (0/1)`.
      * **Respawn Anchor**: `Charges (0–4)`.
      * **Generic `hasAnalogOutputSignal()` Catch-All Fallback**: Any block reporting `state.hasAnalogOutputSignal() == true` (Cauldrons, Composters, Decorated Pots, Cake, Target Blocks, and generic modded blocks) automatically exposes `AnalogSignal (0–15)` and `Normalized (0.0–1.0)`.
    * **Create (`event.registerBlockEntity` via soft-dep)**:
      * Analog Lever (`Signal (0–15)` + `Normalized (0.0–1.0)`), Valve Handle.
      * **Speedometer (`SpeedGaugeBlockEntity`)**: *Simple:* `Speed (Number)` (signed RPM), `AbsSpeed (Number)`; *Advanced:* `Moving (0/1)`.
      * **Stressometer (`StressGaugeBlockEntity`)**: *Simple:* `CurrentStress (Number)`, `MaxStress (Number)`, `StressRatio (0.0–1.0)`, `Overstressed (0/1)`; *Advanced:* `RemainingStress (Number)` (`Max - Current`, for headroom checks before spinning up heavy machines). *(Keep raw SU on `Stressometer` so it retains its survival role while `Wired Speed Regulator` focuses on ratio/RPM.)*
      * **Encased Fan** (`RPM`, `AirFlowRange`, `IsPushing (0/1)`).
      * **Redstone Link** (`Signal (0–15)`, `Normalized (0.0–1.0)`, `IsReceiver (0/1)`, `Freq1 (String — ItemId)`, `Freq2 (String — ItemId)`).
      * **Fluid Tank / Basin & Steam Boiler (`BoilerData`)**: `FillRatio (0.0–1.0)`, `FluidId (String)`, `BoilerLevel (0–18)`, `WaterSupply`, `HeatLevel`, `Active (0/1)`.
      * **Blaze Burner**: `HeatLevel (0–4: None/Smouldering/Fading/Kindled/Seething)`, `BurnTime (Seconds)`.
      * **Mechanical / Windmill Bearing**: `Angle (Degrees)`, `Running (0/1)`, `Assembled (0/1)`.
      * **Rope Pulley & Elevator Pulley**: `Extension (Blocks)`, `Moving (0/1)`.
      * **Item Vault**: `FillRatio (0.0–1.0)`, `TotalItems (Number)`.
      * **Train Station / Track Observer**: `TrainPresent (0/1)`, `TrainName (String)`, `TrainSpeed (Number)`.
      * **Factory Gauge / Stock Link**: `StockCount`, `TargetCount`, `Satisfied (0/1)`.
  * **Schematic & Sable Resilience**: Store wire endpoints on the *receiving* Brasswire chip (relative offset + `notifyNodeMoved` shift hook) so foreign blocks stay untouched and survive Create Schematics and Sable sublevels.
  * **Zero-Waste Polling**: `WireGraphEngine` only polls foreign blocks that currently have an active wire attached.

* [x] **Decoupled `Black-Box Logger` (3×3 Panel Chip / Standalone Block — `[Low TPS]`)** `[Helium]`:
  * **Wire-Native Event Storage (`PortType.LOG_BUFFER`)**:
    * **Inputs**: `Trigger (0/1)` (rising-edge capture), `Message (String)`, optional `Severity (0=Info, 1=Warn, 2=Crit)`, and `Clear (0/1)`.
    * **Auto-Watch Mode (Optional)**: Bind 1–4 digital fault inputs with custom labels to automatically log rising edges without external string gates.
    * **Outputs**: `Log (LogBuffer — immutable ring buffer, 32–64 entries max)`, `LastEntry (String)`, `EntryCount (Number)`, `HasCrit (0/1)`, and `NewLogEntry (1-tick Pulse)` (for driving base chimes/lamps when new entries or Automaton transcripts are archived).
    * **Physicalized Persistence**: Retains its ring buffer in a `DataComponent` when wrenched/broken so a recovered black box can be carried back to a workshop and wired into a `WireScreen` or **`Topographic Holo-Table`** for post-mortem flight-recorder analysis.
    * **Zero Idle Cost**: Only allocates/propagates on rising-edge triggers; static logs do `0` work per tick.

* [x] **Direct-Drag Analog Input UX (Shared by All Sliders, Levers & Rotary Selectors)** `[Orchestrator: Neon]`:
  * **Hold Right-Click to Drag** with camera-locked delta, **Shift (Sneak)** fine control (~20% sensitivity), tactile audio ticks, optional soft center detent, and Toolgun `Configure` / Wrench GUI for `Min`/`Max`/`Step`/`Default`/`Label`.

* [x] **3×3 Panel Micro-Controls & Mini-Readouts** *(Sub-block modules that mount alongside gates on 3×3 panels)* `[Orchestrator: Neon → Helium]` *(`Orchestrator: Neon` for hardware modifiers + `Brass Terminal Post`; `Helium` for remaining `ChipSlotModule` readouts/lamps/chimes)*:
  * **Configurable Per-Slot Hardware Modifiers (Superset — Zero Item Bloat)**: Standard controls in *Simple* mode; optional **Flip-Up Safety Guard**, **Spring-Return**, **Throttle Detents**, and **Keyed Lock** in *Advanced* mode.
  * **Modules**: `3×3 Micro-Slider`, `3×3 Micro-Lever`, `3×3 Illuminated Pushbutton`, `3×3 Micro-Rotary Selector`, `3×3 Mini 3-Digit Indicator`, `3×3 Micro-Dial (Analog Needle Gauge)`, `3×3 Micro-Bargraph`, `3×3 Micro-Scope (Sparkline)`, `3×3 Annunciator Lamp (Jewel Light)`, `3×3 Brass Annunciator Chime` (strictly 3×3 built-in chimes, distinct from full-block `WireSpeaker`), `Brass Terminal Post` (span extender + right-click **Isolation Breaker** + **Test-Tap** port), and `3×3 Rotary Dial / Keypad Chip`.

* [x] **Full-Block Cockpit Controls** `[Helium]`: **Brass Throttle Lever**, **Brass Panel Slider**, and **Configurable Wire Button**.

* [x] **Custom Stylish Seats (Pod Controller Native — Survival-Craftable + Creative Tab)** `[Orchestrator: Neon]`:
  * All inherit from Create's Seat base with zero-mixin NeoForge poses (`Entity#shouldRiderSit()` + passenger attachment offsets):
    * **Cast-Iron & Brass Clawfoot Bathtub** *(1×2, low sit; optional cosmetic water fill & steam over Blaze Burners)*.
    * **Brass Containment Pod** *(HL2 Prisoner Pod — 1×2 vertical riveted shell with articulated ribcage bars; `shouldRiderSit() = false`; doubles as the lore-tied **Phase-Locked Receiver** for the `Emergency Recall Anchor`)*.
    * **Aviator's Captain Chair** *(high-backed leather & brass bridge chair)*.
    * **Exposed-Frame Bucket Seat** *(compact steel frame with brass roll-bar hoop)*.

* [x] **Pod / Seat Controller (Create Seat Linker)** `[Orchestrator: Neon]`:
  * Links to any Create Seat or Brasswire Seat; exposes Pilot Controls (`W/A/S/D`, `Space`, `Shift` with double-tap protection, `LookVec`, `AimPos`, `EyeAngles`), Occupant Telemetry, and Seat Control Inputs (`AllowMount`, `Eject`, `EjectDir`).

* [x] **Create-Native Item Routing, Wireless, Schematicannon & Kinetic Bridges** `[Orchestrator: Neon]`:
  * **Create Schematicannon Integration**: `ISpecialBlockItemRequirement` (requests Tier 1/2/3 Blank Chips), `rotate()`/`mirror()`, pending connection buffer, plus soft-compat Telemetry & Control Adapter (`status`, `progress`, `missing_item`, `run`/`pause`/`stop`).
  * **`Wired Speed Regulator`** (`TargetRPM`, `Enable` → `ActualRPM`, `Overstressed`, `StressRatio`; quantized 4–5 Hz kinetic updates with instant stop/reverse bypass — primary actuator for **Harmonic Dynamo** PID loops).
  * **`Wired Stepper / Angle Controller`** & Tier 3 **`Precision Servo / Torque-Limited Clutch`** (`TargetAngle`, `MaxRPM`, `MaxSU`, `Enable` → `CurrentAngle`, `AtTarget`, `Moving`).
  * **`Wired Stock Requester` (Create 6.0)**: `ItemFilter`/`Count`/`Address`/`Manifest`/`Request` → `Requested`/`Available`, multi-item batch ordering, tag resolution, and locked-network owner respect.
  * **`Redstone Link Bridge` (3×3 Chip)**: `IRedstoneLinkable` with `SpaceTransform` sublevel position, Clipboard frequency cloning, and world-load grace period.
  * **Packager Address / Route Writer** *(Create 6.0 native)*.

* [x] **The Harmonic Dynamo (Create-Linked Spinning Electromagnet — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * **No New Energy Grid**: Vintage spinning-coil electromagnet block driven by Create rotational power (SU/RPM) that supplies a local **magnetic field bus** to nearby/linked Resonance and Tier 3 machines (`Precision Etcher`, `Resonant Calibrator`, `Resonant Dish`, high-amp `WireSpeaker`).
  * **Non-Linear PID-First Physics**:
    * *Narrow Resonance Peak*: Field strength peaks at a specific target RPM ($RPM_{target}$); running too slow starves the field, while running too fast oversaturates the coils and injects harmonic noise.
    * *Load-Dependent Drift*: Turning on connected bus machines dynamically shifts $RPM_{target}$, forcing live speed adjustments via a **PID Controller** (or an early-game "Poor Man's Governor" built from `Subtract`, `Multiply`, `Clamp`) + `Wired Speed Regulator`.
    * *Magnetic Hysteresis (Lag)*: Field responds to RPM changes with slight magnetic inertia—rewarding tuned PID damping over crude on/off switching.
  * **"Pure Field" Charging & Yield Multiplier**: Keeping `TargetDelta` within $\pm 2\%$ for a full cycle illuminates a **Pure Field** indicator—unlocking **Resonant Capacitor / Crystal Cell** charging and granting a flat **bonus yield / zero-reject multiplier** on connected Etchers and Resonant Extractors.
  * **Hybrid Diegetic Feedback & Wire Pins**: Physical analog field needle, Pure Field lamp, and glowing copper coils on the block face, plus wire outputs `FieldStrength (0.0–1.0)`, `TargetDelta (Number)`, `FieldNoise (0.0–1.0)`, and `PureField (0/1)`.

* [x] **Early-Game Gate Math Resource Loops (Tier 1–2 Explicit Payoffs)** `[Orchestrator: Neon]`:
  * **Modulo-Timed "Window Harvesting"**: Growing **Resonant Crystal Clusters** (or atmospheric collectors) hit peak harmonic alignment during a narrow, repeating window (e.g., `WorldTime % 2400` between `0` and `60`). Manual breaking or dumb timers yield standard shards; wiring `WorldTime` → `Modulo` → `Comparator` to trigger a harvester or `WireSpeaker` *only* inside the alignment window yields **Pristine / Charged Shards** (2× value or required for higher-tier chips).
  * **Dynamic Ore-Resonance Matching**: A Resonant Ore chunk entering a tuned Create mill/crusher outputs a per-item `OreFreq` float. Wiring a 2-gate formula (`Clamp(OreFreq * 2 + 16, 32, 128)`) into the mill's `Wired Speed Regulator` dynamically adjusts RPM per chunk for guaranteed **bonus Resonant Dust** and a chance at intact Resonant Crystals.

* [x] **Brass Punchcard System (Universal Physical Read-Only Memory — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * **`Brass Punchcard` Item (Blank, Punched, Corrupted & Tier 3 High-Density)**:
    * Craft **Blank Brass Punchcards** by pressing Brass Sheets (standard Create Mechanical Press recipe, plus a vanilla fallback).
    * Once stamped, a **Punched Card** stores an immutable bundle of `4–8` typed `WireValue` slots (`Number`, `String`, `Vec3`, `ItemFilter`—any mix on one card) in `DataComponents`, plus an optional custom `CardName` and dyeable edge stripe (with a generated hole-pattern sprite).
    * **Corrupted Punchcard Decoding (Math Workbench)**: Looted **Corrupted Brass Punchcards** from ruins/caches won't work in a `Wave Generator` or `Precision Etcher` as-is. Slotting one into a `Brass Card Deck` outputs a scrambled `RawSignal` alongside a shifting `DriftKey` (or `Multiplier`); wiring them through arithmetic gates (`RawSignal - DriftKey`, etc.) and stamping onto a blank card recovers valid frequency presets, Etcher blueprints, or `Holo-Table` coordinates.
    * **Universal Physical Medium**: Carries captured resonant signatures, decoded anomaly bearings, `NetworkKey`s, mob-repel bands, Etcher blueprints, and Makers lore fragments across all machines. Wiped back to blank cleanly in an **`Ultrasonic Bath`**; easily duplicated by crafting Punched Card + Blank Card.
    * **Tier 3 High-Density / Sequenced Macro Cards**: Precision-etched gold-inlaid cards holding `16–32` values or timed step sequences that auto-advance when triggered.
  * **Consolidated Bidirectional `Brass Card Deck` (Single-Slot Reader / Writer — No Mixins)**:
    * Combines the former Card Puncher and Card Reader into one compact brass deck with a recessed card slot (visibly showing the slotted card's dye stripe and hole pattern) and a miniature arbor-press punch head.
    * **Read Mode**: Outputs `CardPresent (0/1)`, `CardName (String)`, and `Out_1`..`Out_8` (progressive port expansion).
    * **Write / Stamp Mode**: Insert a Blank Card, feed live values into `In_1`..`In_8` (or type values + label/color stripe in the GUI), and stamp via a manual brass lever, a wired `Punch` pulse, or Create rotational power (SU). Exposes standard `IItemHandler` for Create Funnels/Belts/Arms.
  * **`Brass Punchcard Carousel` (Wired Multi-Card Array)**:
    * Holds `8–16` cards in a visible brass drum or indexed rack; active card visibly indexes into the read-head when switched.
    * **Inputs**: `SelectIndex (Number)` (`0–15`), `SelectName (String)`, plus `Next` / `Prev` pulse triggers.
    * **Outputs**: `CardPresent (0/1)`, `ActiveIndex (Number)`, `CardName (String)`, and `Out_1`..`Out_8`.
    * **Emergent Synergies**: Wiring a `Timer` into `Next` turns a single `Wave Generator` + `WireSpeaker` into a **time-sliced multi-band perimeter** (cycling Creeper → Phantom → Silverfish bands) or broadcasts **coded 3-tone radio handshakes**; wiring a Carousel's string output into a `Wireless Transceiver`, `Subterranean Telegraph`, or `Recall Anchor`'s `Channel / NetworkKey` pin turns it into a tactile **mechanical speed-dial** between outposts.

* [x] **Quick Manifest & `Network Stock Link` System ("Anti-Level Emitter" — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * **`Network Stock Link` (Read-Only Storage Bridge)**:
    * Attaches to an AE2 cable/interface, Refined Storage 2 network, Create Stock Link, or standard NeoForge `ItemHandler` vault.
    * Accepts a dynamic `Query (ItemFilter / ItemStack)` wire input and outputs `InStock (Number)`, `Craftable (0/1)`, and `Crafting (0/1)`—replacing bulky one-item-per-block Level Emitters.
    * **Shared Single-Pass Stock Aggregation**: Reads from the shared 1-snapshot/sec cache per linked storage network and runs every manifest row's `MatchSpec` predicate against that single pass.
  * **`Manifest / Recipe Chip` (3×3 Panel Module — Manual "Decompose & Compile")**:
    * **Two-State UI (`View` / `Edit`)**: Defaults to the compiled shopping list; clicking **Edit** opens the interactive breakdown tree seeded from a target item, **JEI / EMI recipe transfer**, or a **Create Blueprint / Schematic / Clipboard slot**.
    * **Two-Icon Row Actions**: `[↳]` (**Decompose** 1 level) and `[📌]` (**Pin** `#tag` rows to a specific `ItemStack`).
    * **Compile & Lock**: Freezes the resolved tree into a flat, immutable list of `{MatchSpec, TargetCount}` pairs in `DataComponents` (never touches `RecipeManager` at runtime).
    * **Outputs**: `Progress (0.0–1.0)`, `Complete (0/1)`, plus structured manifest feed for `WireScreen` and `Wired Stock Requester`.

* [x] **Universal Block / NBT / ItemStack Reader Chip (`WireBlockReader`)** `[High TPS]` `[Orchestrator: Neon]`:
  * Outputs `AttachedPos`, `Comparator`, `BlockName`/`BlockId`, NeoForge Capabilities, Wire-Indexed Inventory Inspection (`Slot`), and a rate-limited Live NBT & BlockState Field Picker GUI (`FieldA..D`, default 4–5 Hz).

* [x] **Interactive Wire Touchscreen (`WireTouchscreen`)** `[Orchestrator: Neon]`:
  * **Shared `12 × 12` Bento Canvas Engine** (reused by both `WireTouchscreen` and upgraded `WireScreen`): any non-overlapping widget rectangle `(x, y, w, h)` on a `12 × 12` snap-grid (`12` divides cleanly by 1, 2, 3, 4, 6), plus a **4-page stack** (`0..3`) with local `Go to Page N` tabs, wired `Page` input (change-driven override by default + optional `Lock Page to Wire`), and `ActivePage` output.
  * **Single Block Item (`wire_touchscreen`)**: `Style: Brass CRT | Transparent HUD Glass` (tintable RGB + opacity via `BlockColors`, translucent render type) and `Depth: Back (0..2px) | Middle (7..9px) | Front (14..16px)` for windshields/canopies (`72` blockstates).
  * **3 Labeled Edge/Rear Port Banks ("Computer Tower I/O")**: `Display` (left edge), `Controls` (right edge), and `Bus` (bottom edge). Right-clicking a bank filters the port picker to that subsystem (with a 1-click "Show All" toggle); clicking elsewhere opens the full list.
  * **Player-Local `[⛶]` Focus Mode & Periscope Hand-off**: Clicking `FOCUS_BUTTON` or `CAMERA_LINK` opens a client-local interactive cursor overlay (`WireTouchscreenFocusScreen`) **only for that player** (no wire fires on zoom; Periscope camera renders focus-only with zero second world render). Right-click interacts in-world; Shift+Right-click or Toolgun `Configure` opens the `[Simple | Adv]` Bento editor.
  * **Widgets (Slice A Core + A.2)**: `BUTTON` (`MOMENTARY`/`TOGGLE`/`GO_TO_PAGE`), `FOCUS_BUTTON`, `SLIDER`, `XY_PAD`, `READOUT`, `BARGRAPH`, `LAMP`, `TERMINAL` (word-wrapped & scrollable `ScreenFeed` with row tap output), `TEXT_BOX` (word-wrapped, scrollable large text display reading `In_1..In_8` — including full `String` / `LogBuffer` inputs — or `ScreenFeed`), and `CAMERA_LINK`.
  * **Multi-Block Auto-Spanning & Shared `WireScreen` Pass-Through (Slice B)**: Pure-Java `ScreenSpanLayout` solver (`8×6` max, hard-master preservation for wired/configured panels, `autoSpan` opt-out, `STRETCH` / `ASPECT_FIT` scale modes) + event-driven `ScreenSpanManager` (zero idle ticking, never force-loads chunks), `WireTouchscreen` master absorbing coplanar `WireScreen` tiles with full canvas & click/Focus/Config pass-through, frustum-safe `getRenderBoundingBox` BER rendering, aspect-aware Focus Mode, and spanned text-wrap estimation.

* [x] **State, Timing & Axis Micro-Gate Pack (`Selector`, `Randomizer`, `Ramp / Charge Timer`, `Direction Combiner` & `Counter` Target Upgrade — `[Low TPS]`)** `[Helium]`:
  * *LittleBigPlanet 2*-inspired pure-Java `GateRegistry` state and timing workhorses flashed onto **Tier 1 `Blank Brass Chips`** (plus `rand()` / `rand(min, max)` in `FormulaEvaluator`, procedural 32×32 faceplate sprites satisfying `GateTextureCoverageTest`, and `en_us.json` docs satisfying `ItemDocsCoverageTest`):
  * **`Selector` (`selector` — 2–8 State Exclusive Interlock Switch)**: Stateful one-hot state machine where *exactly one* output (`Out_1..Out_4` in `[Simple]`, `Out_5..Out_8` in `[Adv]`) is `1` at all times (defaulting to Channel 1). Pulsing any `Set_1..Set_8` pin jumps directly to that state while clearing all others; `Next` / `Prev` cycles cleanly across `StateCount (2..8)`; `Reset` returns to State 1; `ActiveIndex (0..N-1)` drives downstream `Mux8`, `Punchcard Carousel`, or `WireScreen` pages.
  * **`Randomizer` (`randomizer` — Shuffle-Bag & Numeric RNG Gate)**: Supports **(a) Shuffle-Bag / No-Repeat 1-of-N Output Mode** (fires a random `Out_1..Out_4/8` on each `Trigger` rising edge without repeating until every channel in the bag has fired, or uniform random in `[Adv]`) and **(b) Numeric Range Sample Mode** (latches a random float or integer in `[Min, Max]` on `Trigger`, with optional `[Adv]` deterministic `Seed`).
  * **`Ramp / Charge Timer` (`ramp_timer` — `0.0 → 1.0` Analog Stopwatch & Drain Timer)**: Outputs continuous `Progress (0.0–1.0)`, `ElapsedSec`, `Running (0/1)`, and a 1-tick `Finished` pulse over `DurationTicks`; supports **`Count Up / Hold`**, **`Charge & Drain`** (smoothly drains back toward `0.0` at `[Adv]` `DrainRate` when `Run` drops early—ideal for hold-to-arm switches, airlock pressurization, door curves, and `SplineTrack` `T` scrubbing), **`One-Shot`**, and **`Auto-Loop`** modes, freezing cleanly across unloaded chunks.
  * **`Direction / Axis Combiner` (`axis_combiner` — Dual-Button `+/−` Analog Mixer)**: Combines `Positive` and `Negative` inputs into a clean `-Scale .. +Scale` output (canceling to `0` when both are held), with optional `[Adv]` `RampPerSec` slew smoothing for 2-button crane, turret, elevator, and door panels.
  * **`Counter` Target & Auto-Wrap Upgrade (`counter`)**: Strict-superset `[Adv]` extension to existing `counter` adding `Target` (`0` = unbounded legacy behavior; `> 0` = target cap), `Wrap (0/1)` auto-reset, `Progress (0.0–1.0)`, and `Reached (0/1)`.

* [ ] **Routing, Mixing, Timing & Bitmask Micro-Gate Pack (`Control Mixer`, `Priority Arbiter`, `Signal Check`, `String Split`, `Debounce`, `Synchronizer`, `Signal Blocker`, `Multi-Stats` & `[Adv]` `Bit Mask / Unpack` — `[Low TPS]`)** `[Helium]` *(use `[Orchestrator: Neon]` if adding a visual 4×8 grid editor for `Control Mixer`)*:
  * **`Priority Arbiter` (`priority_arbiter` — Ranked Exclusive Switch, Tier 1)**: 4 priority-ordered slots `(Val_1..4, Req_1..4)` → `Out`, `WinnerIndex`, and `Granted_1..4`. Automatically hands control to the highest-priority active requester (e.g., *Emergency Collision Avoidance* > *Manual Pilot* > *Autopilot*) without nested `Mux`/`Or`/`Not` trees.
  * **`Signal Check / Pattern Router` (`signal_check`) & `String Split` (`string_split`, Tier 1)**: Matches numbers or strings (exact, numeric range, `*` glob, or bounded safe regex) and routes custom typed `TrueValue` / `FalseValue` outputs plus `Matched` and `Cap1..Cap3` capture groups; `string_split` splits a `String` by delimiter into `Part_1..4` and `Count` (tactile signal routing for train names, radio bands, and `BlockReader`—no chat/command typing UI).
  * **`Debounce / Filter` (`debounce_filter`, Tier 1)**: Exact mirror of `pulse_extender`—turns `ON` only if the input stays continuously high for `HoldTicks` (kills sensor chatter on pressure plates/overstress spikes and enables single-chip "hold 1.5s to confirm" triggers; freezes across unloaded chunks).
  * **`Synchronizer` (`synchronizer` — "All-Ready Barrier", Tier 1)**: Fires a pulse only after *all* wired inputs (`In_1..4`) have pulsed at least once (in any order), then auto-resets—ideal for coordinating parallel Create factory machines before advancing a batch.
  * **`Signal Blocker / Relay` (`signal_blocker`, Tier 1)**: Takes `In (ANY)` + `Allow (0/1)` → `Out (ANY)` with a `HoldLast` vs. `Zero` toggle—cleanly muting or freezing any typed signal (`Vec3`, `String`, `ItemFilter`, `Target`) with one switch.
  * **`Pick Best / Multi-Stats` (`multi_stats`, Tier 1)**: Takes `In_1..4` (`Simple`) / `In_1..8` (`Adv`) and outputs `MinVal`, `MinIndex`, `MaxVal`, `MaxIndex`, `Sum`, and `Avg` (e.g., finding the lowest Create Fluid Tank or hottest boiler across a bank in one chip).
  * **`Brass Control Mixer` (`control_mixer` — 4×8 Axis-to-Actuator Matrix, Tier 2)**: Maps up to 4 pilot axes (`Throttle`, `Pitch`, `Yaw`, `Roll`) to `Out_1..4` (`Simple`) / `Out_1..8` (`Adv`) via signed weights (`-1 / 0 / +1` or continuous gains) with automatic peak-normalization so full throttle never drowns out steering, plus 1-click presets (*Tank Drive*, *Quadcopter X*, *Twin-Prop Airship*, *V-Tail*).
  * **Optional `[Adv]` `Bit Mask / Bit Unpack` (`bit_unpack` / `bit_pack`, Tier 1)**: Strictly for inspecting or assembling existing integer bitmasks (`Crafter` 9-bit `OccupiedMask`, `Chiseled Bookshelf` 6-bit `OccupiedMask`, `fault_latch` 16-bit `FaultMask`, and `WireScreen` Annunciator Grid masks)—leaving general multi-wire bundling to **`Optical Brass Conduit`**.

* [ ] **Toolgun Wiring QoL & Signal Debugging Pack (Multi-Drop Fan-Out, `[Auto-Match]` Pairing, Opt-In Wire Splice & Pulse-Catcher — `[Low TPS]`)** `[Helium]`:
  * **Multi-Drop Fan-Out (`Wire` Mode)**: Holding `Shift` (or enabling sticky-source in Toolgun Settings) keeps the active source port selected after each receiver click so wiring 1 lever/mixer to 8 lamps or thrusters takes 8 clicks instead of 8 round-trips.
  * **`[Auto-Match]` Multi-Port Pairing (`SplitPortPicker` / `Optical Brass Conduit`)**: 1-click button linking every matching port name (`Pitch→Pitch`, `Yaw→Yaw`, `Roll→Roll`, `Speed→Speed`) between two multi-port nodes as normal individual wires (with quick checkboxes before linking, and any unwanted wire easily snipped via `Shift + Left-click`).
  * **Opt-In 1-Click Wire Splice (*Off by Default*)**: Gated behind an explicit **`Allow Wire Splice`** toggle in `WiringToolConfigScreen` (Toolgun Settings) to prevent accidental splices; when enabled, clicking an existing hanging wire with a compatible 1-in/1-out chip automatically splices `Src → NewChip → Dst` in place.
  * **Pulse-Catcher (Live Inspect & `Trace`)**: Visually stretches 1-tick (`50 ms`) pulses for ~0.5s with a subtle flash pip in Goggles/Toolgun inspect overlays and `TraceFlowchartScreen` so edge pulses are never missed at 5 Hz refresh.

* [ ] **`Pod Controller` Cockpit Input Expansion (Seated Mouse, Scroll & Opt-In `AuxKey` Capture — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * Strict-superset expansion of existing `Pod / Seat Controller` adding seated **`PrimaryClick` (LMB)**, **`SecondaryClick` (RMB)**, and **`Scroll`** outputs (via NeoForge `InputEvent`, zero new global keybinds) for firing turrets, releasing docking clamps/supply pods, or rolling throttle directly from a seat.
  * **`[Adv]` Wireable `AuxKey` Capture & `Seated Keybind Mode` (`Auto` / `Override Standard Keybinds` / `Passthrough`)**: Exposes configurable extra keystroke ports (`AuxKey_1..N`) for binary cockpit follow-up actions. Defaults to **`Auto`** (leaves normal keybinds untouched on casual seats; automatically suppresses standard NeoForge `KeyMapping` / `InputEvent.Key` mod keybinds whenever ≥1 `AuxKey` port is wired—without invasive mixins against raw-GLFW mods—and displays a persistent subtle bottom-bar HUD line: **`Cockpit Keys Active — Press [ESC] to release`**).

* [ ] **Cam-Drum Sequencer (`CamSequencer` — 3×3 Panel Chip — `[Low TPS]`)** `[Orchestrator: Neon]` *(Slice A pure-Java engine + Punchcard codec complete; player-facing display name: **`Cam-Drum Sequencer`** — "Cam" = mechanical music-box cam-drum, general-purpose timeline for any in-order events over time)*:
  * Visual multi-track timeline sequencer reimagined diegetically as a pinned brass music-box cam cylinder flashed onto a **Tier 2 `Blank Electron Chip`** on any `WireGateBlock` 3×3 panel (replacing clunky vanilla piston-tape rotators, repeater rings, and manual 16-card Carousel stamping). Works identically in stationary worlds and on moving Create Contraptions / Sable Sublevels, with a miniature sweeping playhead indicator on its 3×3 faceplate and `ClipboardCloneable` / Toolgun Copy-Paste support.
  * **Visual Horizontal Timeline GUI (`8` Tracks × `16–32` Steps, GUI Scale 1–4 Safe `≤ 228px`)**:
    * **`[Simple]` Mode**: Paintable horizontal step-bar grid (`4` tracks × `16` steps — click-and-drag across columns to span multi-step holds without extra pulse extenders), live sweeping **Playhead** cursor, `IntervalTicks` tempo field, **`Loop` vs. `One-Shot`** toggle, and inline `[▶ Play / ⏹ Reset]` test transport buttons.
    * **`[Adv]` Mode**: Expands up to **`8` tracks × `32` steps**, per-span **Numeric Keyframe Values** (servo angles, RPM targets, throttle curves, or `WireSpeaker` frequencies) with per-track **Step vs. Linear Lerp** interpolation, **`Ping-Pong` / `Reverse`** playback modes, and **1-click Brass Punchcard Import / Export** (archiving or loading sequences onto a Macro `Brass Punchcard`).
  * **Transport, Positional Scrubbing, Live Action Recorder & Chaining Pins (`0` Idle CPU Cost)**:
    * **Inputs**: `Play` (`Number` — run while high in `Loop`, or rising-edge trigger in `One-Shot`), `Reset` (`Number` — snaps playhead to step `0`), plus `[Adv]` `IntervalTicks` (`Number`, live tempo modulation), **`Scrub` (`Number`, `0.0–1.0` or step index)**—switching into **Positional Mode** when wired so sliders, levers, Create sensors, or `Counter`s directly scrub or hold the playhead at any point—and **Live Action Recorder (`Record` `0/1` + `Rec_1..4`)** capturing real-time analog inputs from a `Pod Controller`, `Throttle`, or `XY_PAD` directly into keyframe spans as the playhead advances (exportable to a Macro `Brass Punchcard`).
    * **Outputs**: `Out_1..Out_4` (`Simple`) + `Out_5..Out_8` (`Adv`), `ActiveStep` (`Number`), plus `[Adv]` `Running (0/1)` and **`Finished` (1-tick completion pulse)** so `Sequencer A (Finished) → Sequencer B (Play)` (or gating a sub-sequencer's `Play` / `Etched Brass IC`'s `Enable` from a track span) chains multi-stage airlocks, landing gear, `Wired Articulated Arm` routines, `SplineTrack` drives, and show cues end-to-end.
    * **Event-Driven Scheduling**: Requests ticks strictly while actively advancing or recording (`0` idle TPS when paused, finished in `One-Shot`, or driven by `Scrub`, and freezes elapsed step progress cleanly across unloaded chunk boundaries).
  * **Slice D — `[Adv]` Timeline Superset Upgrades** *(strict superset layered cleanly on top of Slices A–C without changing `[Simple]` mode)*:
    * **Typed Track Clips (`Number` / `String` / `Vec3` / `Pulse`)**: Per-track output type selector so one `Cam-Drum Sequencer` coordinates numeric angles/RPMs, `Vec3` arm/hologram targets, `String` speaker cues/train addresses/screen messages, and 1-tick fire pulses on the same playhead.
    * **`Smooth` (Ease-In/Out) Interpolation**: Adds smoothstep easing alongside `Step` and `Linear` for natural door, arm, and spline-drive acceleration.
    * **Intro / Sustain-Loop / Outro Regions**: Optional loop-region markers so a single timeline plays an intro, loops or holds its sustain section while `Play` remains high, and smoothly plays the outro when `Play` drops (e.g., pressurize airlock → hold → vent; deploy landing gear → lock → retract).

* [ ] **Brass Curve / LUT Chip (`curve_lut` — 3×3 Panel Chip — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * Visual 1D transfer-curve / lookup-table chip flashed onto a **Tier 2 `Blank Electron Chip`** (`In`, `Reset` → `Out`) with a tactile 2–8 draggable `(X, Y)` control-point graph (Step vs. Linear/Smooth interpolation, `InMin/InMax` & `OutMin/OutMax`, `ClipboardCloneable` support). Ideal for **Harmonic Dynamo** load-feedforward curves, nonlinear thrust/pitch gain scheduling, boiler curves, and sensor linearization.

* [ ] **Create Dynamic Actuators (`Wired Filter Coupler` & `Wired Linear Controller` — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * **`Wired Filter Coupler`**: Accepts Brasswire's native `ItemFilter` (`MatchSpec`) wire to dynamically set or override the filter slot on an adjacent Create **Brass Funnel**, **Smart Chute**, **Filter**, or **Deployer** (rate-limited, restores safely when unwired)—enabling live recipe-switching production lines driven by a `Brass Punchcard Carousel` or `Manifest Chip`.
  * **`Wired Linear Controller`**: Exact-extension counterpart to `Wired Stepper` / `Precision Servo` driving Create **Mechanical Pistons**, **Gantries**, and **Rope / Elevator Pulleys** to an exact `TargetExtension (Blocks)` with `CurrentExtension`, `AtTarget`, and `Moving` telemetry for multi-floor elevators, hangar doors, and crane trolleys.

* [ ] **Brass Spline / Waypoint Track Chip (`SplineTrack` — 3×3 Panel Chip — `[Low TPS]` / `[High FPS — Optional Guide Ribbon]`)** `[Orchestrator: Neon]`:
  * Multi-node 3D **Catmull-Rom / Cubic Bezier** spline track flashed onto a **Tier 2 `Blank Electron Chip`**. Record `2–16` 3D control points (`P0..P15`) in-world using the Toolgun `Linker` or `Handheld Brass Laser Designator`—serialized strictly as **container-relative `Vec3` offsets** so spline tracks survive Create Schematics, moving Contraptions, and Sable airships (`SpaceTransform`-aware), with `ClipboardCloneable` / Toolgun Copy-Paste support.
  * **Curve Evaluation & Constant-Speed Arc-Length Normalization**: Evaluates `T (0.0–1.0)` (driven by `Ramp / Charge Timer`, `CamSequencer`, or `Micro-Slider`) with `[Adv]` `Tension (0.0–1.0)`, `ClosedLoop (0/1)`, and arc-length re-parameterization so cameras, arms, and visuals travel at uniform speed even across unevenly spaced waypoints. Outputs `Pos (Vec3)`, `LocalOffset (Vec3)`, `Tangent (Vec3)`, `Pitch`, `Yaw`, and `TotalLength`—directly driving **`Wired Articulated Arm`**, **`Camera Block` dolly rigs**, **`Brass Holo-Projector`**, or **`Programmable Clockwork Drones`**.
  * **Visual Spline Ribbon & Guide-Rail Mode (`ShowRibbon` pin / config)**: Optional client-side rendered 3D spline (*Phosphor Laser Curve*, *Glowing Ribbon*, *Dotted Trajectory Preview*, or *Brass Guide-Rail* with configurable `Color`, `Width`, and ~32–48 block distance culling) for visual light-tracks and live trajectory tuning (`0` server tick cost when `T` is static).

* [ ] **Late-Tier Closed-Loop Crafting Challenges (Consolidated to 2 Core Tier 3 Machines + Circuit Compression & Local Bus)** `[Orchestrator: Neon]` *(use `[Orchestrator: Carbon]` for **Etched Brass ICs** & **Optical Brass Conduits** sub-graph compression)*:
  * *(Design Guardrail: Reward precision with bonus yields and pause/stall on drift rather than destroying expensive ingredients; provide pure-signal standalone fallbacks when Create is absent.)*
  * **1. Torque- & Field-Sensitive `Precision Etcher` (+ Overclocking & Surge Loop)**:
    * Greedily pulls up to its massive SU cap and warns ahead via `IncomingSurgeSU (Number)` so players read `Stressometer` `RemainingStress` and shed non-essential loads before overstressing.
    * Kinetic stress jitter or noisy **Harmonic Dynamo** field introduces **phase drift** into the etch. Players can intentionally **overclock** it (high RPM / tight headroom) for dramatically faster chip throughput at the cost of a higher **fouled-chip reject rate**, sorting rejects onto a belt through an **Ultrasonic Bath** to strip them back into reusable blanks and looping them back into the input.
    * Stamps **Tier 3 Blank Precision Chips**, **Editable & Nestable `Etched Brass ICs`**, and **`Optical Brass Conduits`**.
  * **Editable, Nestable `Etched Brass ICs` (Bounded Encapsulated Sub-Circuits)**:
    * Bakes a working 3×3 circuit board into a single compact 3×3 chip with **custom named external passthrough pins** (multiple typed inputs/outputs leading cleanly out to the wider circuit) and a built-in master **`Enable (0/1)`** subsystem power pin (`0` idle CPU cost when disabled).
    * Re-editable on a workbench/etcher (no rebuilding from scratch) and exportable/shareable via Brass Punchcards.
    * **Strict Nesting & Complexity Guardrails**: Enforces a hard server-configurable **nesting depth cap (default max depth `3`)** and **total flattened internal-node cap** to prevent infinitely deep chips and keep rendering & TPS flat (internal chips never render separately in-world).
  * **`Optical Brass Conduits` (Multi-Signal Passthrough Bus) & Local `Batch Reader` / `Action Group Broadcaster`**:
    * Clean multi-pin passthrough conduit carrying a named multi-wire bundle between rooms, decks, or sub-panels without spiderweb clutter (no manual bit-packing required).
    * **`Local Batch Reader`** & **`Action Group Broadcaster`** (Tier 2/3 3×3 chips operating over a connected `Optical Brass Conduit` / `Brass Terminal Post` bus or local named group): `Batch Reader` outputs `Sum`, `Avg`, `Min`, `Max`, and `Count` across all identically labeled/tagged nodes on the bus; `Action Group Broadcaster` pushes one command value to all matching named receivers in lockstep.
  * **2. `Resonant Calibrator` (Benchtop Signal-Cleaning Trainer)**:
    * Emits a noisy/oscillating `ReferenceSignal (Number)` requiring a conditioned counter-signal—visually tunable via `WireScreen` Oscilloscope Mode (using the 4 plain-English signal fixes: *Jitter* → `Smoother`, *Weak Signal* → `Math Multiply`, *Drift* → `Drift Blocker`, *Interference* → `Wave Generator` + `Math Subtract`).
    * Produces calibrated **Resonant Lenses** (installed into the `Resonant Dish`, `WireHUD`, `Holo-Table`, and `Toolgun`) and **Multiplexed / Interdimensional Radio** cores—directly teaching the exact skill needed for world-scale `Resonant Dish` hunting.
  * *(Dynamic On-Demand Assembly is handled natively via Create + `Manifest Chip` + `Wired Stock Requester` + `Brass Punchcard Carousel`—no extra bespoke crafting block needed.)*

* [x] **Smart Mode — Neat Wire Placement on Vanilla & Modded Blocks** `[Orchestrator: Carbon]`:
  * **Automatic `VoxelShape` Surface Snapping (Default Fallback)**: Query the target block's `getShape()` (`VoxelShape`) and raycast along the incoming wire direction (or clicked face) to find the exact surface hit point and surface normal—never blindly anchor to `(0.5, 0.5, 0.5)`. On flat faces, snap to a clean sub-grid (face center or `1/16`-block pixel increments) and render a universal **brass terminal lug** flush against the surface normal.
  * **Multi-Wire Fan-Out & Normal Exit Stubs**: Extrude every wire straight out along the surface normal for `2–3 px` before curving onto its Smart Mode route (preventing diagonal corner-clipping through stairs, casings, or adjacent blocks). When multiple wires attach to the same foreign block face, automatically distribute their terminal lugs along a clean horizontal/vertical line (using angular sorting) so lugs never Z-fight.
  * **Data-Driven Anchor Overrides (`data/brasswire/anchors/*.json`)**: Load optional JSON overrides mapping a block ID (plus `FACING`/blockstate properties) to hand-tuned local `(x, y, z)` offsets and normal vectors. Include built-in overrides for moving/iconic machines (e.g., pinning Create's Schematicannon to its static base plate so wires never plug into the rotating barrel) and support `/reload` for modpack datapacks.

* [ ] **Wire Screen Upgrades (Shared `12 × 12` Bento Canvas, Single-Master Auto-Spanning, Direct-Mount Auto-Bind, 16-Input Progressive Ports & Phased Display Modes)** `[High FPS — Oscilloscope / Icon Widgets]` `[Orchestrator: Carbon → Neon → Helium]` *(`Orchestrator: Carbon` for multi-block master auto-spanning, chunk/schematic merge-split & Ledger `#CYCLE!` AST; `Orchestrator: Neon` for Oscilloscope, Manifest Board, Tactical Radar, Vector/Pixel Canvas & icon widgets; `Helium` for Annunciator Grid, Oscilloscope Trigger-Freeze, Book, Event Log & Bargraph modes)*:
  * [x] **Connected Bezels, Master Auto-Spanning & Direct-Mount Auto-Bind**: Auto-spans across adjacent unwired coplanar screens sharing the `12 × 12` Bento Canvas engine with `WireTouchscreen`; when `0` manual wires are attached, auto-binds to the mounted backing block's `IWireNode` outputs with a crisp diegetic `AUTO` badge. Supports up to **16 inputs** (`In_1`..`In_16`) with progressive port reveal and `Auto` dynamic layout adaptation.
  * **Phase 1 Display Modes (Core v1)**:
    * [x] **Universal Multi-Channel Oscilloscope / Strip-Chart**: Client-side rolling buffer plotting **any** 2–3 numeric float inputs (`RPM`, `Stress`, `Dynamo Field`, `Agitation`, `Altitude`, `PID Debug`, or acoustic waveforms), with configurable Timebase, Y-Axis Range, and faint green **target amplitude band + `SignalClarity`** overlay when wired to a `Resonant Calibrator` or `Decoder`.
    * [ ] **Oscilloscope Single-Shot Trigger-Freeze**: Armable rising/falling threshold trigger on `WireScreen` Oscilloscope Mode that freezes the trace on capture (plus manual `Arm / Resume` button in Focus/Config) so players can inspect fast 1-tick transients, PID step responses, and Dynamo surges calmly.
    * [x] **Live Manifest Completion Board**: Renders compiled `Manifest Chip` + `Network Stock Link` rows with cycling tag icons.
    * [x] **Annunciator / Master Caution Grid**: 8–16 digital inputs or 16-bit bitmask → backlit industrial fault tiles + `AnyAlarm (0/1)`.
  * **Phase 2 Display Modes (v2+ Rollout)**:
    * [x] **Ledger / Sheet Mode (Touchscreen-Native)**: Reactive spreadsheet up to `8×16`, compiled AST formula engine, bidirectional wire binding, `0` idle tick cost. Runs natively on `WireTouchscreen` either as a full-canvas page or as a Bento widget rectangle on multi-block spanned screens:
      * **Direct Touch & Focus Editing**: In-world Right-click taps select cells (emitting `SelectedRow`, `SelectedCol`, `SelectedValue`) or toggle boolean/checkbox cells directly; clicking a cell inside player-local **Focus Mode** edits literals or formulas (`=SUM(A1:A4)`, etc.) inline without leaving the touchscreen.
      * **Touch Scroll & Pagination**: Vertical/horizontal scrolling via Focus mouse-wheel or touch scrollbar/arrow zones, plus wired `Page`/row-window inputs.
    * **Manual / Book Mode** (Written Book / Create Clipboard with wired `Page` input).
    * **3-Tier Tactical Map + 3D Vector Radar Mode**: Tier 1 static Focus-mode pins (0 wires, ~24 pins), Tier 2 1–4 moving `Vec3` wire points, Tier 3 single `OverlayFeed` string wire (up to 32 declarative vector primitives: icons, boxes, diamonds, rings, arrows, lines, height stalks; tap-to-select outputs).
    * **Declarative Vector Canvas & `8×8` / `16×16` Bitmask Pixel Matrix Widget**: Promotes Tactical Map's 32-primitive declarative `OverlayFeed` draw engine into a standalone reusable `WireTouchscreen` Bento widget alongside a simple `8×8` / `16×16` bitmask pixel light matrix—unlocking custom ship hull-damage diagrams, animated factory floorplans, custom gauges, and touchscreen mini-games with zero scripting VM.
    * **Static Art / Punchcard Backgrounds (Resource-Pack Safe)**: No arbitrary URLs/uploads; built-in `32×32`–`64×64` retro art + server/modpack resource-pack `textures/screen_art/*.png` referenced by ID (e.g., stamped onto a Brass Punchcard).
    * **Event Log / Black-Box Display Mode** (pure consumer for `LogBuffer`).
    * **Primary Flight Display (Artificial Horizon)**, **Bargraph / Tank Bank**, **Split-Flap / Station Board**, and **Grid-Slot / Quadrant MFD Layout Editor**.
  * [x] **Shared Item, Fluid & Effect Icon Widgets**: Cached flat-glass rendering for `ItemFilter`, `FluidId`, and `EffectId` with distance culling (~32–48 blocks).

* [ ] **Wired Articulated Arm (Coordinate-Driven Item, Block & Sublevel Manipulator — `[Low TPS]`)** `[Orchestrator: Carbon]`:
  * Standalone `Vec3`-driven manipulator with client-side IK, zero idle cost, and Tier 3 **High-Speed Wired Arm** upgrade.
  * **Modes**: `0` = Item Mode, `1` = Block Mode (atomic NBT transfer, anti-dupe/anti-grief `FakePlayer` / `#brasswire:arm_immovable` guardrails), `2` = Sable Sublevel Grapple (PD lock, mass-scaled slewing, momentum on release, bounded upward BFS cycle/self-grab prevention, single-owner handoff, fail-safe release).
  * **Closed-Loop Telemetry**: *Simple:* `AtTarget`, `Holding`, `HeldItem`, `Blocked`; *Advanced:* `ActualPos`, `PositionError`, `LoadStrain`, `PayloadMass`.

---

## Priority 4 — Sensors, Phase Block, Physics & Thrusters Pack

* [ ] **Brass Chronometer (Wall Block & 3×3 Module — `[Low TPS]`)** `[Helium]`: Animated brass clock face with configurable alarm pins (`Alarm`, `TimeOfDay`, `Hour`, `Minute`).

* [ ] **World / Weather / Astronomical & Hydro Sensor (3×3 Chip — `[Low TPS]`)** `[Helium]`: `IsRaining`, `IsThundering`, `CanSeeSky`, `TimeOfDay`, `MoonPhase`, `BlockLight`, `SkyLight`, **`SunElevation` / `SunVec`** (for sun-tracking mirrors/shutters), plus low-cost compartment telemetry: **`Submerged (0/1)`**, **`FluidId (String)`**, bounded **`WaterDepth`** (`0` instant early-out when dry; O(1) heightmap / 32–64 block upward cap at 2–4 Hz only while wired), and **`NearbyFire (0/1)`** (adjacent/3×3×3 check at 2 Hz when wired).

* [ ] **Accelerometer / Impact Sensor (3×3 Chip — `[Low TPS]`)** `[Helium]`: `AccelVec`, `GForce`, `Impact (Pulse)`.

* [ ] **Hull / Perimeter Breach Detector (Event-Driven — `[Low TPS]`)** `[Helium]`: NeoForge block-break/explosion event listener (`Breached`, `BreachPos`, `BreachCount`).

* [ ] **GPS / Compass Navigation Chip** `[Helium]`: Compact 3×3 chip outputting Sable-aware `Position`, `Velocity`, `Facing`, plus a **Compass / Lodestone Slot** (`TargetPos`, `Direction`, `Heading`, `Distance`, `Valid`).

* [ ] **Sable Vehicle Sensor Telemetry Upgrade (`SubLevel`, `AngVel` & `LocalVelocity`)** `[Helium]`: Expose `SubLevel (Target)`, body-frame **`AngVel (Vec3: PitchRate, YawRate, RollRate)`** (deg/s via quaternion delta for wobble-free PID flight damping without Euler ±180° wrap spikes), and ship-relative **`LocalVelocity (Vec3: Right, Up, Forward)`** on `SableVehicleSensor`.

* [ ] **Sublevel / Contraption Proximity Sensor (`[Low TPS]`)** `[Orchestrator: Neon]`: Dedicated sensor for nearby Sable sublevels or Create contraptions (`Detected`, `ClosestSubLevel (Target)`, `Distance`, `RelativePos`).

* [ ] **Resonance Tag & Tag Sensor (`BrassTag` & `BrassTagSensor` — 3×3 Chips — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * *LittleBigPlanet 2*-inspired named & color-coded spatial marker pair (`Tier 1 Blank Brass Chip` for `Resonance Tag`; `Tier 2 Blank Electron Chip` for `Tag Sensor`) backed by an `O(1)` per-dimension/sublevel spatial registry (zero broad entity/chunk scanning; works seamlessly across stationary blocks, moving Create Contraptions, and Sable Sublevels via `SpaceTransform`).
  * **`Resonance Tag` (3×3 Marker)**: Broadcasts its configured `TagName (String)` + `Color` while `Active` (`1` by default, wireable to toggle tags dynamically).
  * **`Tag Sensor` (3×3 Detector)**: Filters by `MatchTag (String)` / `Color` within `Radius (0.5–32 blocks)`, outputting `Detected (0/1)`, `MatchCount`, `Distance`, `WorldPos (Vec3)`, and `LocalOffset (Vec3)`—purpose-built for elevator floor alignment, crane/gantry end-stops, automated train/airship docking bays, and physical key-block puzzles.

* [ ] **Short-Range Keyed Wireless Transceiver (Tier 2 — 1-to-1 — `[Low TPS]`)** `[Orchestrator: Neon]`:
  * Pulled forward from P5A so survival Sable airships and moving Contraptions have clean typed (`Number`/`Vec3`/`String`/`Target`/`ANY`) wireless links before endgame (no degrading to 0–15 Redstone Links). Bidirectional TX/RX pins, keyed/private by default via Sync Punchcard, `Configure`, or `Punchcard Carousel` `Channel / NetworkKey` string, using `SpaceTransform` world-space range checks (Open-Band Pirate Radio, Interdimensional Relay, and Tier 3 8–16 Multiplexed Bundles follow in P5A).

* [ ] **Consolidated `Entity & Spill Census Sensor` (`[High TPS]`)** `[Orchestrator: Neon]`:
  * Unifies the former `Zone / Proximity Sensor`, `Entity Targeter`, and `Spill / Census Sensor` into one staggered 4–5 Hz spatial scanner (also inspectable via a `InTarget (Target)` input for targeted entity telemetry).
  * **Outputs**: `Count`, `ClosestTarget (Target)`, `Triggered`, `LooseItems` (belt spill watchdog), filterable census (`Players`, `Hostiles`, `Passives`, `Villagers`, `ItemFilter`), entity telemetry (`Name`, `Position`, `EyePos`, `Velocity`, `LookDir`, `Health`, `MaxHealth`, `IsHostile`, `IsPlayer`, `IsOnGround`, `Effects`), and optional adjacent **Crop / Growth Inspector** (`GrowthRatio`, `Mature`).

* [ ] **Wired Sculk Acoustic Sensor (`WireSculkSensor`)** *(Deep Dark Sound Detector + Inaudible Spectrum)* `[High TPS]` `[Orchestrator: Neon]`:
  * Listens to Minecraft vibrations, audible sounds, and **inaudible Infrasound (`< 20 Hz`) / Ultrasound (`> 20,000 Hz`)** emissions, respecting Wool occlusion.
  * Multi-slot overlapping outputs (4 concurrent slots) with frequency/category filter (`Active`, `SoundName`, `Position`, `Distance`, `Frequency`, `Source`, plus Warden `HeartbeatFreq` / `Agitation`).

* [ ] **Ranger + Laser 2.0 & 3×3 Compact Ultrasonic Rangefinder** `[High TPS]` `[Orchestrator: Neon]`:
  * **Ranger + Laser 2.0**: Full-block long-range raycast sensor (`Distance`, `HitPos`, `HitNormal`, `HitTarget`, `HitBlock`, `Hit`, default 4–5 Hz) with optional visible Laser 2.0 beam.
  * **3×3 Compact Ultrasonic Rangefinder**: Micro-module short-range (`8–16` block) variant sharing `Ranger`'s staggered `level.clip()` raycast for drone wall-avoidance and auto-landing gear.

* [ ] **Survival-Balanced Wireable Thrusters & Create Flywheel Gyro** *(Streamlined — No Overheat Mechanic)* `[Orchestrator: Neon]`:
  * **Survival Linear Thruster** (`Throttle -1..1`) and **Survival Vector Thruster** (`ForceVec (Vec3)`, ±35°–45° gimbal cone) with data-driven fluid fuels, proportional burn rate, 1,000–2,000 mB internal buffer, and `FuelRatio` / `BurnRate` / `Thrusting` telemetry.
  * **Survival `Brass Flywheel Gyro / Reaction Wheel` (Create SU/RPM-Powered)**: Spins an internal brass flywheel off onboard Create rotational power to build angular momentum and apply bounded survival stabilization / attitude torque (`TorqueVec (Vec3)` or `StabilizeStrength` → `StoredMomentum`, `Saturated`) so survival airships and submarines stay level without burning thruster fuel non-stop (leaving instant zero-cost `Keep Upright` Creative-only).

* [ ] **Electromagnetic Docking Coupler, `Harmonic Dynamo` Electromagnet Mode & Wired Brass Winch** `[Orchestrator: Carbon]`:
  * **`Harmonic Dynamo` Physical Variable Electromagnet Mode**: Adds an optional `Polarity (-1 Repel / 0 Off [default] / +1 Attract)` input (plus `[Adv]` `Radius` and optional `ItemFilter`) to the existing `Harmonic Dynamo` so the same Create-driven spinning electromagnet physically pulls or repels items, minecarts, mobs, and nearby Sable cargo pods with force scaling from `FieldStrength` (guarded by a server-config force/velocity safety clamp). Whenever `FieldNoise > 0` (untuned RPM, oversaturation, or sudden bus load spikes), fluctuating magnetic fields inject physical jitter/surging into pulled objects and nearby **`Electromagnetic Docking Couplers`**—making pods shudder or drift until your PID restores `PureField`.
  * **`Electromagnetic Docking Coupler`**: Magnetic docking clamp (`Lock (0/1)` → `Docked (0/1)`, `Partner (Target)`) that physically locks two aligned Sable sublevels (or a ship and base hangar / detachable cargo pod) using bounded PD-lock & cycle-prevention math—and **bridges 4–8 typed signals cleanly across the mated clamp** while docked, acting as an umbilical plug without dangling cross-sublevel cables.
  * **`Wired Brass Winch` (+ `[Adv]` Spring / Elastic Mode)**: Compact cable drum (`TargetLength` / `ReelSpeed`, `Release` → `CurrentLength`, `Tension`, `Attached`) for lowering cargo slings, rescue harnesses, sky-hooks, or diving bells on a length-controlled tether. In `[Adv]` **`Spring / Elastic`** mode, exposes `Stiffness` and `Damping` inputs applying a Hooke's-law elastic tether around `TargetLength` (for bungee tethers, shock-absorbing cargo slings, slingshots, and bouncy moorings—distinct from vehicle wheel suspension struts handled via Aeronautics/Offroad & Gadgets & Gizmos compat).

* [ ] **`Wired Shipyard Glue Nozzle & Physics Assembler` (Pressurized Fluid-Tank Drydock Nozzle + Onboard `Physics Assembler` Hook — `[High TPS]`)** `[Orchestrator: Carbon]`:
  * **Server Config Kill-Switches**: Independently toggleable via **`enableWiredShipyardAssembler`** and **`enableRecursiveGlue`** in Server Config (plus `maxRecursiveGlueBlocks`, `maxShipyardSpan`, `shipyardAssembleCooldownTicks`, and `maxNearbySublevels`) so server admins and modpacks can disable wired assembly or recursive gluing cleanly.
  * **Pressurized Raw-Gunk Fluid Nozzle (`IFluidHandler` — No Sheet-Metal Tubes)**: Connects directly to Create Fluid Pipes/Tanks (`1,000–2,000 mB` internal buffer) and automatically determines glue type from the piped liquid via a NeoForge Data Map: **`#c:honey` (`create:honey`) → Honey Glue**, and **`#c:slime` → Super Glue** (including a lightweight Brasswire **`Liquid Slime / Mucilage`** fluid mixed in a Create Basin from `Slimeballs + Water` so pure Create packs don't need Tinkers' Construct). Trades material efficiency for massive time efficiency—spraying configurable **`mB` per newly glued block** (`0 mB` if already glued), burning real vats of honey/slime much faster per block than hand-squeezing sheet-metal tubes while gluing an entire hull in one pulse.
  * **Stationary Drydock Targeting (`Wired Shipyard Glue Nozzle & Assembler`)**: Stays bolted to a hangar wall/ceiling and targets a **`SeedPos / TargetPos (Vec3)`** across an air gap (`≤ 16–24` blocks) without sucking itself onto the newly assembled ship:
    * **Glue Modes (Standalone Base Create + Aeronautics)**: **`Box` Mode** (`CornerA`, `CornerB`, `ClearGlue` for surgical sub-assemblies with separate moving rudders/turrets) and **`Recursive Midair` Mode** (`SeedPos`, optional `BoundsMin/Max`—flood-fills connected midair blocks and stamps minimal overlapping Super Glue or Honey Glue boxes).
    * **Comedic Honey-Squirt Launch Visual**: Firing midair **Honey Glue** emits a wet comedic *squelch / splort* and launches a parabolic stream of sticky golden honey blobs/droplets (`FALLING_HONEY` / `LANDING_HONEY` arc) from the brass nozzle straight onto `SeedPos`, splatting in a golden sheen across the floating hull as the glue stamps (pale mint/slime-green squirt arc for Liquid Slime / Super Glue; distance-culled within client particle budgets).
    * **Physics Assembly Stage *(Soft-Compat when Create: Simulated / Aeronautics is loaded)*:** Rising-edge `Assemble` trigger invokes Aeronautics' public sublevel assembly hook (or remotely triggers a Schematicannon-printed `Physics Assembler` at `TargetPos`, verified against the JAR with **zero Mixins**) and outputs **`AssembledSubLevel (Target)`**, `GluedBlocks`, `FluidAmount`, `FluidRatio (0..1)`, `Fault (0/1)`, and `FaultReason (String)`—plus direct writable `DataAttachment` ports (`Assemble`, `Disassemble`) on Aeronautics' native **`Physics Assembler`** for onboard ship landing/takeoff grid-locking.
  * **Six Locked-In Safety Guardrails**: (1) **Atomic "Never Rip the Earth" Flood-Fill Guard** (`#brasswire:non_stick_pad` drydock cradles act as clean stop-walls like air, whereas hitting `maxRecursiveGlueBlocks` default `512–1,024` / `32³` span, `#brasswire:unmovable`, or unisolated natural terrain `#c:stones`/`#minecraft:dirt` aborts 100% atomically with `0 mB` fluid drained and `0` blocks assembled), (2) **Bulk Per-Block Fluid Drain** (`0 mB` spent if already glued; aborts cleanly with `"LOW_GLUE_FLUID"` if the tank buffer lacks the required `mB`), (3) **Rising-Edge Lock, Hard Cooldown (`60–100` ticks) & Nearby Active-Sublevel Cap**, (4) **Owner `FakePlayer` / Claim & `allowTargetingOtherSublevels = false` Protection**, (5) **Low-Velocity Unobstructed Grid-Aligned Disassembly Only**, and (6) **Zero-Mixin Soft-Compat Degradation** (`#c:slime` Super Glue works standalone; `#c:honey` Honey Glue / `Assemble` report `COMPAT OFFLINE` cleanly when Aeronautics is absent or config-disabled).

* [ ] **Phase / Fading Block** `[Orchestrator: Carbon]`: Chunk-baked wireable block with live `Solid (0/1)`, `Color`, static block-model mimic, and rate-limited `Light` (≤2 Hz).

* [ ] **Admin / Creative-Only Physics, Teleport & Chunkloader Blocks** *(no survival recipe, Creative/OP-only, server clamps)* `[Orchestrator: Carbon]`:
  * **`ApplyForce` & `ApplyAngForce` (3×3 micro-chips)**, **Creative Linear/Vector Thrusters**, **Hoverball**, **Keep Upright (Gyro)**, **Wired Admin Portal (`WirePortal`)**, **Sable Sublevel Directory Chip (`SableDirectory`)**, and **Wired Chunkloader (`WireChunkloader`)** `[High TPS]`.

---

## Priority 5A — Core Comms, Telemetry & Visuals

* [ ] **High-Speed Memory (RAM / ROM Chip)** `[Helium]`: Single 3×3 indexed storage chip (64–256 typed cells) with GUI table editor & Clipboard support.

* [ ] **Handheld Field Tools** `[Helium]`:
  * **Handheld Wireless Signal Radio**: `4× Buttons`, `2× Sliders`, `1× Status Text Field`, event-driven.
  * **Handheld Brass Laser Designator**: Standalone target pointer (*Click-to-Ping* / *Hold-to-Track*, action-bar clarity, `SpaceTransform` sublevel-aware).
  * **Handheld Brass Spectrum Analyzer (Tier 2 Field Tool)**: Throttled 2–4 Hz active-channel sniffer & direction finder (graduates into the Tier 3 Toolgun Precision Lens / `WireHUD` view).

* [ ] **Multi-Purpose Brass Speaker / Klaxon (`WireSpeaker`), Inaudible Spectrum & Derivative Acoustic Tech** `[Orchestrator: Neon]`:
  * **Sound Effect & Synth Mode**: Full `SoundId (String)` playback, built-in waveforms, industrial presets (`Tone/Pattern`), optional strobe/steam puff, and searchable Sound Browser GUI with local preview.
  * **Infrasound (`< 20 Hz`) & Ultrasound (`> 20,000 Hz`)**: Propagate silently through the simulation graph with zero ear fatigue (optional subtle air-ripple visual).
  * **Active Noise Cancellation (180° Phase Inversion)**: Broadcasting an identical frequency 180° out of phase cancels incoming acoustic signals locally (factory dead zones near Deep Dark, dish interference cancellation, multiplayer counter-jamming).
  * **Ultrasound Derivative Tech**:
    * **Selective Mob Repeller / Herder + Creeper-Face Punchcard Breadcrumb**: Mob families dislike specific ultrasonic bands; lootable Creeper-face Punchcard teaches the mechanic diegetically.
    * **Resonant Shattering (`#brasswire:brittle`)**: High-amplitude short-cone ultrasound shatters glass, ice, pointed dripstone, and amethyst clusters.
    * **Ultrasonic Bath (Universal Workshop Cleaner)**: Strips **Fouled Chips** back to blanks, wipes stamped **Brass Punchcards** back to blank, strips oxidation/wax off copper, and bleaches dyed wool/concrete.
  * **Infrasound Derivative Tech**:
    * **Deep Dark / Warden Jammer & Lure**: Decoy or footstep-masking hum.
    * **Bidirectional `Subterranean Telegraph` & "Dead Man's Switch"**: Long-range infrasonic pulses punching through solid stone (accepts `Channel / NetworkKey` from a `Punchcard Carousel`); pairs with Sentinel telemetry to fire an automatic SOS pulse if the player drops to critical health or loses signal deep underground.

* [ ] **Advanced Wireless Upgrades (`Open-Band Pirate Radio`, `Interdimensional Radio Relay` & `Multiplexed Bundle`)** `[Orchestrator: Neon]`:
  * Builds on P4's Tier 2 keyed 1-to-1 `Short-Range Wireless Transceiver`:
  * **Open-Band "Pirate Radio" Mode**: Unkeyed public broadcast toggle triangulatable via `Resonant Dish` + `Oscilloscope`.
  * **Interdimensional Radio Relay (Tier 2+ / Calibrated)**: Bridges Overworld, Nether, and End (Sable sublevels always inherit host dimension via `SpaceTransform`).
  * **Multiplexed Telemetry Bundle (Tier 3)**: 8–16 named signals on one mast + `SignalStrength (0.0–1.0)`.

* [ ] **Player Telemetry Link (`Personal Transceiver` — `[Low TPS]`) & Opt-In Curios** `[Orchestrator: Neon]`:
  * O(1) UUID lookup (4–5 Hz), **Brass Transponder** Curios opt-in kill-switch, built-in configurable **Black-Box Logger**, Inventory/Item/Potion Watchdogs, Spatial/Biome/Vitals telemetry, and Wireless Gear Downlink (`Chime`, `Toast`, `Aux1`/`Aux2` for info-tech Curios).

* [ ] **Wired HUD (Curios Visor / Aviator Monocle) & Camera / Full-Screen Periscope Viewport** `[Orchestrator: Neon / Carbon]` *(`Orchestrator: Neon` for screen-space `WireHUD`; `Orchestrator: Carbon` for remote `Camera Block` / PiP `Periscope Viewport` render pass)*:
  * 100% client-side screen-space HUD sharing the Wire Screen Widget Engine, with Tier 3 **Tactical `WireHUD` Lenses** (3D AR markers + PiP Periscope) and green/amber/red `NO LINK` status indicators.
  * `Camera Block` (`CameraRef` `TARGET_REF`) + Full-Screen `Periscope Viewport` with separate numeric control loop (`Pitch`, `Yaw`, `Zoom`, `Active`) plus `[Adv]` **Spline Dolly & `LookAt` Cutscene Mode** (`DollyOffset (Vec3)` and `LookAtPos (Vec3)` pairing directly with `SplineTrack` + `CamSequencer` / `Ramp Timer` for classic GMod *Catmull-Rom Cameras* / Wiremod-style camera rails, clamped to a server-configurable `≤ 24–32` block tether radius with solid-block collision/line-of-sight clamping to prevent through-wall X-ray abuse).

* [ ] **Brass Hologram Emitter (Holo-Projector) & Topographic Holo-Table** `[High FPS]` `[Orchestrator: Carbon]`:
  * **Standard Mode**: Client-side 3D primitives & 60 FPS animated block-model holograms (accepting `Pos / Offset (Vec3)` and `Pitch` / `Yaw` so holograms can glide smoothly along `SplineTrack` rails), plus a **3D Floating Billboard Text Mode** (`Text (String)`, `Color`, `Scale`, `FaceCamera (0/1)`) for diegetic world-space labels, bay numbers, and machine status callouts.
  * **Topographic Holo-Table Mode (Calibrated Lens) & Black-Box Flight-Recorder Playback**: 3D amber wireframe terrain relief from client-side heightmaps with live `Vec3` pins (waypoints, sublevels, Seismic Thumper caves/Resonant Veins, triangulated Makers Caches/Harmonic Vaults, Harmonic Echoes, `Warden Heart Jar` seismic radar) + **60-second Black-Box Flight-Recorder Playback** (with optional Automaton Head NTSB narration).

---

## Priority 5B — The Narrative & Resonance Arc (Soft Breadcrumbs — Config-Gated Expansion)

> **Server Config Toggle:** All Priority 5B worldgen structures (Makers Caches, Harmonic Vaults), custom phase entities (Harmonic Echoes, Harmonic Leviathan), and narrative companion mechanics are cleanly gated behind server config / datapack toggles (e.g., `enableResonanceExpansion`) so pure-wiring servers and modpacks can opt in or out without affecting Core Platform blocks.

* [ ] **Resonant Structure Radar (*Voices of the Void* Signal Loop) & Brass Seismic Thumper** `[Orchestrator: Neon]`:
  * Dual-axis `Resonant Dish` (`Azimuth` + `Elevation`) outputting noisy locks cleaned in stages (`Smoother`, `Math Multiply`, `Drift Blocker`, `Wave Generator` + `Math Subtract`) into clean `Vec3` bearings/messages stampable onto Brass Punchcards. Includes eerie ambient "Ghost Pings".
  * **Brass Seismic Thumper & Deterministic 3D Resonance Cell Grid**: Plots subsurface caves and **Latent Resonant Veins** onto the `Holo-Table`; sustaining the matching `WireSpeaker` frequency crystallizes the vein once and logs the cell ID as depleted in a sparse `LongOpenHashSet`.

* [ ] **Makers Supply Caches (Logic Locks) & Harmonic Vaults (Acoustic Lockpicking — Sensor-Rewarded Exploration)** `[Orchestrator: Neon]`:
  * **Rare by Foot, Reliable by Sensor**: Outside of the Deep Dark and Ancient Cities, both Caches and Vaults spawn buried inside stone pockets with no surface tells. Every unopened box emits a faint, periodic carrier beacon—sweeping a **`Resonant Dish`** + **`Oscilloscope`** reveals the bearing and distinguishes a Logic-Lock Cache from a Harmonic Vault; triangulating two bearings lets the **`Brass Card Deck`** stamp a coordinate Punchcard for the **`Holo-Table`**, and the **Sentinel's Curiosity Detour** homes in on the final ~20 blocks through stone. Once looted, the beacon dies permanently.
  * **Makers Supply Caches (Tier 1–2 Logic Locks)**: Expose two live, drifting output pins (`A`, `B`) alongside an etched brass plate showing the required math relation (`A + B`, `Abs(A - B)`, `Clamp(A * 2, 0, 100)`). Players wire 2–3 math gates on-site and hold the matching live result on `UnlockIn` for ~5 seconds to pop it open for **Brass Punchcards**, pre-etched chips, Resonant Dust, or Automaton memory fragments.
  * **Harmonic Vaults (Tier 2–3 Acoustic Lockpicking)**: Sealed brass vault doors humming with a faint, drifting chord; matching the frequency/waveform/phase with `Wave Generator` + `WireSpeaker` (or Sentinel) resonates them open for rare Brass Punchcards, pre-etched chips, and Makers lore.

* [ ] **Out-of-Phase Mobs ("Harmonic Echoes") & 3-Tier Breadcrumb Trail** `[Orchestrator: Neon]`:
  * Intangible phase-shifted mobs visible as amber wireframes via `Periscope` / `WireHUD` / `Holo-Table` and injecting static into nearby `Oscilloscope`s; matching their frequency via `WireSpeaker` snaps them into physical space for **Harmonic Filaments / Phase Shards**.
  * 3-tier breadcrumb trail: Camera/HUD ghosts + Corrupted Punchcards → Synchronized Spikes & Oscilloscope Transits → Holo-Table Shadow + automatic Black-Box transit bookmarks.

* [ ] **Two-Stage Warden Acoustic Containment & 1×1 `Warden Heart Jar`** `[Orchestrator: Neon]`:
  * *Stage 1*: Infrasonic masking wave locks a Warden in a docile trance for transport/containment; `WireSculkSensor` tracks `HeartbeatFreq` + `Agitation` to provoke directed Sonic Booms into a **Resonant Collector** for **Sonic Charges**.
  * *Stage 2*: Craft a **Sculk-Stasis Bell Jar** (jump-started by Sonic Charges / **Bottled Storm-Charge**) to collapse a sedated Warden into a compact **1×1 `Warden Heart Jar`**—acting as a wired Bio-Acoustic Transducer, a **passive through-wall motion sensor** (`VibrationLevel`), and a `Holo-Table` seismic entity radar upgrade.

* [ ] **Salvaged Automaton Head (Diegetic Companion, Micro-Phased Sentinel, Self-Test Bounties & Co-Op Anchor)** `[Orchestrator: Carbon → Neon]` *(`Orchestrator: Carbon` for `HeadID` shared-consciousness state machine & wall-phasing Sentinel tether; `Orchestrator: Neon` / `Helium` for `bounties/*.json`, dialogue & Touchscreen UI)*:
  * **Discovery & Bootstrapping**: Lootable 1×1 tarnished brass head wired to a `WireScreen` (`TextOut`) to boot—zero quest books.
  * **Progressive Wired Senses & Diegetic Mute**: `TextOut`, `HUDLink`, `SensorIn` (**Live Signal-Cleaning Co-Pilot** for `Resonant Dish` / `Oscilloscope` / `Dynamo`), and `VoiceOut`. Unplugging pins or wiring a physical Lever acts as a diegetic mute switch (with the multi-day re-wire Easter egg).
  * **Automaton Head "Self-Test Bounties" (Diegetic Tutorial Quests — `data/brasswire/bounties/*.json`)**:
    * Exposes `TestA (Number)`, `TestB (Number)`, and `CalibIn (Number)` (active only during a bounty; zero idle cost) to walk players through live circuit tutorials: *Tier 1* (offset zeroing, clamping, hysteresis), *Tier 2* (modulo pulse alignment, smoothing, Dynamo `Pure Field` hold), and *Tier 3* (dish/calibrator noise cancellation).
    * **Rewards**: Unlocks tangible companion perks (expanded Curiosity Detour range, Echolocation pulse radius, new `Out_Freq` presets), logs Black-Box lore, or prints a **stamped Brass Punchcard** pointing to a nearby Makers Cache or Harmonic Vault.
  * **Touchscreen Diegetic Options Menu (`TouchIn` + `ScreenOut`)**: Retro-terminal Companion Config UI on `WireTouchscreen` (Hostile Stance, Curiosity Detours, Echolocation, Commentary, Agency Pin Permissions).
  * **Micro-Phased Sentinel Form (Distinct from Clockwork Drones)**: Zero-collision shoulder-orbit tether gliding through walls with amber wireframe shimmer (foreshadowing the Leviathan & `Phase-Shift Harness`); cannot carry cargo/block arrows; carries `WireSpeaker` (`Out_Freq` repel), `HUDLink`, **Echolocation ("Bat Mode")**, and **Curiosity Detours (*"Ooh, what's that?"*)** flagging nearby Echoes, Resonant Ore, Shriekers, buried Makers Caches/Vaults (final ~20-block homing), or messy wiring.
  * **Autonomous Agency Outputs (`Out_A`, `Out_B`, `Out_Freq`, `MediaURL`)**: Fires pins autonomously based on what it sees—players choose whether to grant real authority (turrets, klaxons, Supply Drop Pods, Warden Heart) or maliciously comply.
  * **Shared Consciousness (`HeadID`), Black-Box Archive Alerts & Cross-`HeadID` Banter**: Craftable Replica Heads sync to the same `HeadID`; mute-proof Black-Box archiving fires LED blink + `NewLogEntry` pulse + HUD toast; wiring two different `HeadID`s together triggers multiplayer owner-roasting banter.

* [ ] **Endgame Capstone — "The Harmonic Leviathan" & `Phase-Shift Harness`** `[Orchestrator: Carbon]`:
  * Zero-collision, non-hostile, pausable 3-phase engineering puzzle boss (Multiplayer-safe: **Repeatable Transits**, **Scoped 256–512 Block Engagement Theater**, **Natural Multi-Pilot Co-Op**):
    1. *Detection & Carrier Lock*: Triangulate with Resonant Dishes + `Warden Heart Jar` Bio-Amplifier.
    2. *Synchronized Node Pinning*: Fleet of **Clockwork Drones** (running `Brass IC`s) pinning 3–6 orbiting Resonance Nodes.
    3. *Harmonic Collapse*: Overdriven Sonic Pulse from `Warden Heart Jar` at 100% alignment crystallizes the **Phase Core**.
  * **Reward — `Phase-Shift Harness`**: Survival "Observer Mode" powered by a Resonant Cell (recharged via **Lightning Harvester / Bottled Storm-Charge**); floats through solid blocks with brass wireframe overlay while keeping the **Brass Toolgun** usable inside sealed hulls, balanced by a finite Phase Anchor tether and accelerated drain inside solid blocks.

---

## Priority 5C — Fleet, Logistics Crown Jewels, Ponder & Cross-Mod Pack

* [ ] **Atmospheric Lightning Harvester & Storm Battery** `[Helium]`: Brass Tesla spire tied to `Weather Sensor` (`IsThundering`) and surge/grounding logic; generates massive bursts of Rotational Surge / **Bottled Storm-Charge** (used to recharge `Phase-Shift Harness` Resonant Cells and jump-start `Sculk-Stasis Bell Jars`).

* [ ] **Create Ponder Scenes (3 Short Tutorials)** `[Helium]`:
  * **3×3 Panels, Dynamo & Wiring Basics** (placing chips, tuning a Dynamo PID, using the Toolgun).
  * **Cockpit Flight Loop** (Pod Controller + GPS + Thrusters).
  * **Master Screen Spanning** (auto-expansion, scale modes, and Touchscreen pass-through).

* [ ] **Selected Cross-Mod Integrations (Optional Soft-Dependencies — Full Port Catalog in `docs/INTEGRATIONS.md`)** `[Helium / Orchestrator: Neon]` *(`Helium` for read-only capability adapters; `Orchestrator: Neon` for `WATERMeDIA`, `Aeronautics / Propulsion / Gadgets & Gizmos`, `Project Red` bundled bus & unified `Computer Interface` — all isolated behind the shared **Fault-Tolerant Compat Quarantine, Dormant Stub & Writable `DataAttachment` Spine** above)*:
  * **WATERMeDIA Video Playback (`WireMediaPlayer` Widget — `[High FPS]`)**: `URL`, `Play`, `Volume`, `Seek`, `Loop` → `Time`, `Duration`, `Playing`, `Ready`; domain allowlist, client mute, `SpaceTransform` sublevel audio distance fix.
  * **Create: Aeronautics (Offroad) & `Create Aeronautics: Gadgets & Gizmos` (`2.0+`)**: Bidirectional `GadgetsDataBridgeBlock` (`Advanced Data Link` / `Set Data` & `Get Data` bridge) + direct writable `IWireNode` capability hooks covering **Wired Suspension Springs**, **Thrusters / ION Thrusters / RCS Thrusters / Thruster Bearings & Gimbals / Propulsion Boosters**, Servo/Vector/Aileron Bearings, Smart Gearboxes, and Physics Gantries, plus wired control/telemetry for **Wheel Mounts & Tires** (steering, drive, braking, adjustable suspension) and Redstone Magnets from *Create: Aeronautics*' Offroad module, with optional soft-compat hooks for ***Create: Mechanical Drive*** (Suspension Struts, Torsion Bars, Tracks, Car Gearboxes) and ***Create Aeronautics: Through Mud*** (adjustable suspension & inflatable tires).
  * **Aeronautics Propulsion & Thruster Addon Bridges (Direct Writable `IWireNode` Capabilities — No Mixins)**:
    * ***`Create Propulsion: Simulated`***: Direct writable `IWireNode` capability adapters for **Thrusters** (1×1 / 2×2×2 / 3×3×3 liquid, Ion FE, Creative), **RCS Thrusters**, and **Vector / Liquid Vector / Creative Vector Thrusters** (`Throttle`, `Vector (Vec3)`, `Pitch`, `Yaw` inputs → `FuelRatio`, `Oxidizer`, `Thrusting` telemetry), plus read-only `Lidar` & `Hydropump` adapters.
    * **Additional Thruster Addons**: Direct writable `IWireNode` adapters (where public APIs allow, alongside native `Analog Redstone Bridge` / `Redstone Link Bridge` support) for ***Create: Simulated Thrusters***, ***Create: Linked Thrusters***, and ***Aeronautics: Calibrated***.
  * **Curated Vanilla & Base-Create Writable `DataAttachment` Upgrades**: Direct writable `DataAttachment` ports on Vanilla **`Crafter`** (`DisableMask`), **`Sign` / `Hanging Sign`** (`Line_1..4`), **`Bell`** (`Ring`), and **`Hopper`** (`Enabled`), plus Create **`Rotational Speed Controller`** (`TargetRPM`), **`Nixie Tube` / `Display Board`** (`Text`), **Create Display Links**, **Create Big Cannons**, **Create Trains**, **Create: Radars (`5.0+`)**, and **Cutaway** (live seam-view wire inspection).
  * **Project Red (NeoForge 1.21.1)**: `Bundled Bus Bridge` (`IBundledTile` / `IBundledEmitter`) + Expansion read-only adapters.
  * **Unified `Computer Interface` Block**: Shared core with thin shims for **CC: Tweaked**, **OpenComputers: Rebooted**, and **OC2**.
  * **Tech & Magic Capability Adapters (Read-Only Baseline + Curated Safe Public Setters per `docs/INTEGRATIONS.md`)**: **Integrated Dynamics**, **PneumaticCraft: Repressurized**, **Super Factory Manager** (pulse triggers), **Thaumaturge** (`compileOnly`, strictly read-only, zero mixins), **AE2 & RS2**, **Mekanism**, **Ars Nouveau**, **Iron's Spells 'n Spellbooks**, **Immersive Engineering**, and **Extreme Reactors / Powah!** (incl. curated public Control Rod `Insertion` / `Scram` pins).

* [ ] **Precision Point-Defense & Utility Turrets** `[Orchestrator: Neon]`: Fast-slewing 1-block gimbals (`TargetYaw`, `TargetPitch`, `Fire`) with swappable brass barrels (*Point-Defense Flak*, *Searchlight*, *Grapple/Net*, *Potion/Extinguisher*, *Resonant Emitter*).

* [ ] **Orbital / Pneumatic Supply Drop Pods** `[Orchestrator: Neon]`: Handheld **Brass Signal Flare** / **Laser Designator** (or automated **Automaton Head / Sentinel** low-supply trigger) → base `Wired Stock Requester` → **Brass Launch Mortar** fires a parachuting supply capsule onto the target `Vec3`.

* [ ] **Programmable Clockwork Drones** `[Orchestrator: Carbon]`: Flying mini-chassis with a 2×2 / 3×3 chip bay (or `Etched Brass IC` socket) + Wireless Transceiver; players wire their own flight/logistics/scouting/Leviathan-pinning brain.

* [ ] **Emergency Recall / Phase-Locked Ejector** `[Orchestrator: Carbon]`: Base-side rescue rig driven by `Player Telemetry Link` or `Subterranean Telegraph` Dead Man's Switch (accepts `Channel / NetworkKey` from `Punchcard Carousel`); consumes a calibrated Resonance Crystal to yank the player back into their **Brass Containment Pod**.

---

## Pre-Release & Distribution Checklist

* [ ] **Author Outreach & Courtesy Check** `[Helium]`: Politely message the authors of all soft-dependencies, libraries, and source/inspiration materials listed in **`docs/INSPIRATIONS.md`** and **`docs/INTEGRATIONS.md`** before public release.
* [ ] **License Compliance Audit** `[Orchestrator: Neon]`: Double-check license restrictions, attribution requirements, and redistribution rules for every dependency, asset, and compat bridge in **`docs/INTEGRATIONS.md`**—especially `WATERMeDIA`, Create/Flywheel, Sable APIs, and **`Leclowndu93150/Thaumaturge` ("All Rights Reserved" — never bundle or copy code, aspect icons, or textures)**.