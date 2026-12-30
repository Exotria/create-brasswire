# Create: Brasswire — Refined Roadmap & To-Do List

## Core Architectural Decisions (Locked In)
- **4th Signal Type — `PortType.TARGET` (`Target/Ref`)**: Dedicated wire type & color (distinct from Number/String/Vector3) for passing Entity UUIDs and Sable Sublevel IDs cleanly from sensors into actuators, while remaining compatible with `PortType.ANY` (RAM/ROM, Wireless Radio, Mux, Sample-and-Hold, Screens).
- **Multi-Mode Toolgun Switching**: **Shift + Right-click in air** (when idle, no pending wire) opens a **Radial Mode Wheel**; **Right-click in air** opens the Toolgun settings screen (with mode tabs).
- **Consolidated Multi-Mode Chips (Zero Inventory Bloat)**: Follow the `WireGate` / `RedstoneBridge` pattern by grouping closely related chips into configurable multi-mode items (**Analog Input** chip for Throttle/Dial/Keypad; **FX Emitter** chip for Particles/Trail/Tesla Arc), while keeping full blocks distinct where physical silhouette matters.
- **Clean Separation of Block vs. Visual Transforms**:
  - **Phase / Fading Block** stays chunk-baked & fast (`Solid`, `Color`, static block mimic, rate-limited `Light ≤ 2 Hz`).
  - **Brass Holo-Projector** owns all smooth 60 FPS continuous transforms (`Pos`, `Rot`, `Scale`, `Alpha`, 3D primitives, block-model holograms) purely client-side with zero chunk rebuilds.
- **Shared Screen & HUD Widget Engine**: Quick **1-click presets** + **Tile/Quadrant Grid Layout** (shared between Wire Screens and personal Wired HUD via Create Clipboard), with seamless connected bezels across adjacent screens and a dedicated **Interactive Wire Touchscreen**.
- **Creative/Admin Physics Packaging**: Raw `ApplyForce` & `ApplyAngForce` are 3x3 micro-chips; **Thruster**, **Hoverball**, and **Keep Upright (Gyro)** are distinct visual Creative/Admin blocks.
- **Multiplayer & FPS Safety**: Server config toggles for `allowTargetingPlayers`, max effect/target radius, force/torque clamps, and client-side per-player mute/particle/holo/screen budgets.

---

## Performance & Lag Guardrails (Apply Across All Packs)
- **Existing Code Polish**:
  - Replace `Block.UPDATE_ALL_IMMEDIATE` with non-immediate chunk remesh (`Block.UPDATE_CLIENTS`) in `AbstractWireBlockEntity.refreshClientModel` so blinking indicators/redstone bridges don't stall dense Create chunks.
  - Add a bounding-distance filter (`<= 48` blocks) to `WireLevelRenderer.collectExistingAnchorsClient` for mega-bases with 1,000+ wire blocks.
- **New Features Guardrails**:
  - **`WireBlockReader`**: Prefer direct NeoForge Capabilities (`IItemHandler` / `IFluidHandler` / `IEnergyStorage` / `getAnalogOutputSignal`); only snapshot NBT when a custom NBT field path is actually bound; stagger polling (`(tick + posHash) % interval`, default 2–5 Hz) with a tag-size guard.
  - **Dynamic Light (`RGB Lamp`, `Phase Block`)**: Rate-limit block light-level updates to `≤ 1–2 Hz` (or quantized steps) while letting emissive RGB color tint animate smoothly.
  - **Spatial Sensors (`Ranger`, `Entity Targeter`, `Zone Sensor`)**: Staggered low-Hz polling (default 4–10 Hz) + optional on-demand `Scan` trigger, zero work when `Active == 0`, and hard server range caps.
  - **Oscilloscope / Trails / Holos / Particles**: Keep oscilloscope waveform history strictly client-side (only sync latest scalar sample at `≤ 5–10 Hz`); batch all 3D beams/trails/holos in `WireLevelRenderer` with distance culling and per-frame caps.
  - **High-Res Chip Textures**: Target **32×32** (max 64×64) to keep block texture atlas usage tiny in large modpacks.
  - **`WireChunkloader`**: Enforce strict server caps (`maxChunkloadersPerPlayer`, `maxRadius`, `requireOwnerOnline`, `creativeOnly`) and guaranteed ticket cleanup on break/unload/deactivate.

---

## Priority 1 — Polish & Stability Pack
- [ ] **Chunk-Border Safety & Reactor Protection**:
  - Guard `AbstractWireBlockEntity.onChunkUnloaded()` vs `setRemoved()` so unloading chunks can never trigger false stale-wire pruning in `WireGraphEngine` on the unload tick, and notify downstream subscribers when a chunk reloads.
  - Freeze time-integrating stateful gates (**PID Controller**, **Smoother**, **Timer**) while any wired input is in an unloaded chunk (preventing PID windup/spazzing) and expose a `LinkValid / SourceLoaded` check for fail-safe reactor SCRAM logic.
- [ ] **Higher-Resolution Gate & Chip Textures**: Upgrade `gate_*.png` (and chip face sprites) to 32×32 (or 64×64) so symbols read crisply up close on 4×4px micro-chips while preserving `GateTextureCoverageTest`.
- [ ] **Non-Wireable 3x3 Chip Label Plates**: Decorative label/icon plates that fit into any empty 3x3 chip slot alongside gates, buttons, and warning lights. Zero wire ports / zero graph overhead; supports short readable text and built-in warning/control-panel icons, custom color/tint, Create Clipboard copy/paste, contraption rendering, and survival recipe.
- [ ] **RGB Upgrade on `WireIndicator` + Wireable RGB Lamp**:
  - Upgrade existing `WireIndicator` to natively support RGB (`Vector3 (R, G, B 0–255)` as well as 24-bit hex on `Color`).
  - Add full-block wireable **RGB Lamp / Navigation Beacon** with live `Color` and rate-limited `Light` level (0–15).
- [ ] **Consolidated FX Emitter Chip (Particles, Trails & Tesla Arc)**:
  - Single 3x3 configurable chip with 3 modes:
    - **Particles**: Wireable `Active`, `Rate`, `Target`, `Pos (Vec3)`, `Velocity/Dir (Vec3)`, `Color (RGB/Hex)`, `Size/Spread`, and `ParticleId (String)`. Curated survival-safe presets + arbitrary vanilla/modded Minecraft particle IDs (heavy/abusable effects & high rates gated behind **Creative/OP-only mode** + allowlist/denylist and FPS caps).
    - **Trail**: Smooth glowing ribbon behind moving Sable airships, contraptions, or tracked targets (`Active`, `Target`, `Color`, `Width`, `Lifetime`), rendered in `WireLevelRenderer`.
    - **Tesla Arc**: Jagged electric bolt between two `Vec3` points or a `Target`.
- [ ] **Core Gate Additions (Pure-Java `WireGate` Ops)**:
  - **Quaternion / Shortest-Arc Rotation Gate(s)**: Gimbal-lock-free shortest-arc rotation deltas (`QuatAngleDelta` / `ShortestArcTorque` outputting local rotation error for PID / `ApplyAngForce`, plus `VecRotateByAngles` / `QuatSlerp`).
  - **Coordinate Transform Gate (`World ↔ Local`)**: Converts world `TargetPos` into ship-local `(Right, Up, Forward)` offsets and vice versa using ship `Pos` + orientation.
  - **Formula / Expression Gate ("E2-Lite")**: Higher-tier survival craft (e.g., Precision Mechanism + Brass) evaluating a safe 1-line math/vector expression (`A, B, C, D` → 1 output) so small circuits stay visual while heavy avionics math stays clean.
  - **Multiplexer (`Mux`) & Sample-and-Hold Gates**: Switch 4–8 feeds onto one screen/actuator, or latch a value/position/target on a trigger edge.

## Priority 2 — Multi-Mode Brass Toolgun
Opened via **Shift + Right-click in air** (when idle) Radial Mode Wheel + mode tabs in settings:
- [ ] **Wire Mode** *(existing)* — link ports, route waypoints, clear wires.
- [ ] **Wire Restyler / Debugger** — click existing wires to recolor, toggle invisible, change thickness/sag, bulk-clear a chip, or inspect live values without rewiring.
- [ ] **Entity / Seat / Sublevel Linker** — click a Create Seat, entity, or Sable airship to bind it to a Pod Controller, Entity Targeter, or `ApplyForce` chip.
- [ ] **Measuring Stick / Ruler** — click two points for exact distance, `(dX, dY, dZ)` delta vector, and pitch/yaw (copyable into Constant / PID / Holo chips; complements live Sable-aware GPS subtraction).
- [ ] **Mass Center / Total Mass Inspector** — point at a Sable sublevel/airship to display a 3D Center-of-Mass crosshair and mass/inertia readout.
- [ ] **Circuit Duplicator** — copy & paste an entire 3x3 chip face including internal jumpers and gate configs.
- [ ] **Label Tool** — click any 3x3 slot to quickly stamp or edit a Chip Label Plate.

## Priority 3 — Cockpit, Screens, Touchscreen & Create Bridges Pack
- [ ] **Wire Screen Upgrades (Stage 1: Presets, Connected Bezels & Transparent Windshield HUD)**:
  - **Connected Bezels**: Adjacent coplanar `WireScreen` blocks seamlessly drop inner bezel seams into a clean multi-monitor bridge panel while preserving independent quadrant/panel behavior (zero multiblock fragility on contraptions/chunk edges).
  - **Screen Frame / Glass Styles**: Opaque Brass CRT, **Transparent Windshield / HUD Glass** (clear HUD overlay so windshields double as live cockpit displays), and frameless industrial styles.
  - **Rich Display Presets** *(shared with Wired HUD)*:
    - **Oscilloscope / Scrolling Waveform Graph** (single or multi-trace client-side rolling time-series graph for PID tuning, RPM/altitude history).
    - **Color-Shifting Bars & Threshold Gauges** (horizontal/vertical bars & segmented LED bargraphs shifting color by value, e.g., green → amber → red).
    - **Brass Needle Dial Gauge** (tick marks, sweep arc, redline zone).
    - **Artificial Horizon / Pitch-Roll Attitude Indicator** & **Scrolling Compass Tape**.
    - **2D Radar / Blip Plotter** (plots entity/waypoint `Vec3` coordinates relative to ship heading).
    - **Status Annunciator / Warning Tile** (solid/flashing alert badge triggered by threshold/boolean).
    - **Scrolling Console / Event Log** (multi-line ring buffer).
- [ ] **Wire Screen Upgrades (Stage 2: Grid-Slot Multi-Block MFD Designer)**:
  - Optional linked 2×2 / N×M widget spanning using an intuitive **grid-slot / quadrant layout editor** (assign, swap, or span widgets cleanly across cells — crisp at Minecraft font scale, shareable with Wired HUD via Create Clipboard).
- [ ] **Interactive Wire Touchscreen (`WireTouchscreen`)**:
  - Dedicated clickable screen block (supports both opaque Brass CRT & Transparent HUD Glass; **Right-click** interacts, **Shift+Right-click** configures, matching `WireButton`; works live on moving contraptions & Sable airships).
  - **Coordinate Grid / XY Radar Pad Mode**: Click directly on the grid to output normalized `TouchX`, `TouchY` (`-1..1` or `0..1`), `TouchVec (Vec3)`, and `Pressed` pulse (e.g., click to set flight heading, steering vector, or target coordinates).
  - **Button Pad / Control Matrix Mode**: Clickable labeled tiles (e.g. 2×2 / 3×2 / 4×2) that toggle or pulse and shift color live (e.g., click to light up green, with optional wired feedback inputs).
- [ ] **Pod / Seat Controller (Create Seat Linker)**:
  - Links to any Create Seat (stationary, contraption, train, or Sable airship) — 100% survival-friendly, deterministic, zero-lag entity interface.
  - **Pilot Controls** *(when a player is seated)*: `W/A/S/D`, `Space`, `Shift`, `LookVec`, `AimPos`, `EyeAngles` via delta-only + throttled look packets, with safe **double-tap Shift** dismount protection when capturing `Shift`.
  - **Occupant Telemetry** *(works for both players AND seated mobs/creatures)*: `Occupied (0/1)`, `Occupant (Target)`, `Name`, `EntityType`, `IsPlayer`, `IsHostile`, `IsBaby`, `Health`, `MaxHealth`, `LookDir (Vec3)`, and `Effects (String)`.
  - **Seat Control Inputs**: `AllowMount (0/1)` (locks creatures/players out of sitting), `Eject (rising edge)` (immediately kicks out the current occupant), and optional `EjectDir (Vec3)` (places/gently nudges the ejected occupant onto a chosen adjacent N/S/E/W/up side with a survival-safe velocity clamp for Create belt/chute sorting). Optional config filters for `AllowPlayers` / `AllowMobs`.
- [ ] **Consolidated Analog Panel Input Chip**: Single 3x3 configurable chip with 3 distinct 3D models & modes (**Throttle Lever / Slider**, **Rotary Dial**, **Keypad** with 1-tick `Submit` pulse), outputting exact floats/integers and working live on moving contraptions.
- [ ] **Universal Block / NBT / ItemStack Reader Chip (`WireBlockReader`)** *(works on Create AND any modded block like Thaumaturge warded jars)*:
  - Attaches flush to the side of any vanilla or modded block and exposes:
    - `AttachedPos (Vec3)` (exact coordinates of the attached Depot/Chest/Belt — ready to wire straight into a Wired Mechanical Arm), plus direct `Comparator (0–15)` analog output (via `getAnalogOutputSignal`).
    - `BlockName` / `BlockId` plus auto-detected NeoForge Capabilities (`Amount`, `Capacity`, `FillRatio`, `ContentName` for items/fluids/energy & Create tanks/boilers/stress).
    - **Wire-Indexed Inventory / ItemStack Inspection**: Optional `Slot (Number)` input (e.g. scanned with a `Counter` gate) to inspect any slot in an attached `IItemHandler` (Chest, Vault, Depot) and output `SlotCount`, `Count`, `ItemId`, `ModId` (instant mod-based sorting), `ItemName`, `Damage`/`MaxDamage`/`DurabilityPct`, `Enchantments`, `HasEnchant`, and custom `DataComponent` fields.
    - **Live NBT & BlockState Field Picker GUI**: Browse the attached block's actual live BlockState properties, BlockEntity NBT keys, or slot ItemStack components (e.g. `Aspect` → `"Aer"`, `Amount` → `48`) and bind up to 4 `FieldA..D` outputs (`Number`/`String`) with optional prefix-strip/cleanup — staggered rate-limited polling (delta-only updates + size guard).
- [ ] **Create-Native Item Routing, Wired Mechanical Arm & Servo Bridges**:
  - **Wired Mechanical Arm (`WireMechanicalArm`)**: Inherits directly from Create's `ArmBlock` / `ArmBlockEntity` (same kinetic rotational power, RPM-scaled swing speed, articulated arm renderer, and reach limit) — takes **live wire inputs** `SourcePos (Vec3)`, `TargetPos (Vec3)`, `Run / Trigger`, and optional `MaxCount` instead of pre-selected placement bindings! Supports all Create `ArmInteractionPoint`s and outputs `Busy`, `Holding`, `ItemId`, `ModId`, and `Delivered` (1-tick pulse).
  - **Packager Address / Route Writer** *(Create 6.0 native)*: Wire a dynamic `Address (String)` (e.g. `ModId`, `"Repair"`, `"Enchanted"`) + `Trigger` into an adjacent Create **Packager** (or `WireLogisticsBridge`) so Create's own Chain Conveyors and Frogports physically route items across your base without custom tubes — plus optional adjacent-face `PushDir (0–5)` transfer for tight local chest-to-chest sorting.
  - **Kinetic Servo Adapter Chip**: Wireable target RPM control on an adjacent Create **Rotation Speed Controller** (keeps Create's clutches, gearshifts, and bearings authentically mechanical).

## Priority 4 — Sensors, Phase Block, Physics & Admin Pack
- [ ] **Phase / Fading Block**: Chunk-baked, zero-lag wireable block with live `Solid (0/1)` collision toggle (Fading Door / forcefield), `Color`, static block-model mimic (copy via click/Clipboard), and rate-limited `Light` (`≤ 2 Hz`).
- [ ] **Ranger + Laser 2.0**:
  - Raycast sensor outputting `Distance`, `HitPos (Vec3)`, `HitNormal (Vec3)`, `HitTarget (Target)`, `HitBlock`, and `Hit (0/1)`.
  - Optional visible **Laser 2.0** beam (`ShowBeam`, `Color`, `Width`), **defaulting the placing player as the laser owner/source**.
- [ ] **GPS / Compass Navigation Chip**:
  - Compact 3x3 chip outputting its own live Sable-aware world `Position`, `Velocity`, and `Facing` (so subtracting two GPS chips measures live moving distances/vectors).
  - **Compass / Lodestone Slot**: Right-click with any Compass (especially a **Lodestone Compass** via `DataComponents.LODESTONE_TRACKER`, plus vanilla world-spawn Compass or Recovery Compass) to output `TargetPos (Vec3)`, normalized `Direction (Vec3)`, `Heading (0–360°)`, `Distance`, and `Valid (0/1)`.
- [ ] **Zone / Proximity Sensor**: Configurable sphere/box volume sensor outputting `Count`, `ClosestTarget (Target)`, and `Triggered` for hangar doors, landing pads, and proximity alarms.
- [ ] **Sable Sublevel `Target` Export**: Expose `SubLevel (Target)` on `SableVehicleSensor` so ships can export their target reference to ground-based `ApplyForce`/`ApplyAngForce` chips, `WirePortal`, or RAM.
- [ ] **Entity Targeter / Entity Sensor Chip** *(GMod Target Finder + Entity Marker)*:
  - Target nearby entities by filter (player, hostile, passive/animal, item, projectile, Toolgun-marked; server-configurable `allowTargetingPlayers` & max radius) or inspect a wired `InTarget (Target)`.
  - Export `Valid`, `Target (Target)`, `Name`, `Position (Vec3)`, `EyePos (Vec3)`, `Velocity (Vec3)`, `LookDir (Vec3)`, `Health`, `MaxHealth`, `IsHostile`, `IsPlayer`, `IsOnGround`, and `Effects (String)`.
- [ ] **Admin / Creative-Only Physics, Teleport & Chunkloader Blocks**:
  - **`ApplyForce` & `ApplyAngForce` (3x3 micro-chips)**: Act on containing Sable sublevel, or a remote Sable sublevel / entity via `Target (Target)` — with Local vs. World vector toggle.
  - **Thruster, Hoverball, & Keep Upright (Gyro) (distinct visual Creative/Admin blocks)**: Drop-in wireable flight & hovercraft blocks that read clearly at a glance on ship builds.
  - **Wired Admin Portal (`WirePortal`)**: Wireable `Active (0/1)`, `TargetPos (Vec3)` (world coords or sublevel-local offset), optional `TargetDim (String)`, `Target (Target)` (accepts a Sable sublevel reference to jump directly onto any moving/glitched airship), `Bidirectional (0/1)` (return link while the source portal chunk is loaded, or paired portal-to-portal), and `Color` tint; outputs `Teleported` pulse & `LastEntity (Target)` with safe non-suffocating landing placement.
  - **Sable Sublevel Directory Chip (`SableDirectory`)**: Admin/Creative scanner querying all live Sable sublevels; wire `Index (Number)` to output `Count`, `SubLevel (Target)`, `Name (String)`, `Position (Vec3)`, and `Valid (0/1)`.
  - **Wired Chunkloader (`WireChunkloader`)**: Uses NeoForge chunk-forcing tickets with wireable `Active (0/1)` and `Radius`, outputting `Loaded (0/1)` and `ChunkCount`. Fully server-configurable (`creativeOnly` toggle, `maxChunkloadersPerPlayer`, `maxRadius`, `requireOwnerOnline`).
  - Strictly gated: **no survival recipe** for admin blocks, **Creative/OP-only placement & editing**, and **configurable server clamps/limits**.

## Priority 5 — Avionics, Fleet & Advanced Visuals Pack
- [ ] **Wireless Radio / Transceiver**: Typed (`Number`, `Vector3`, `String`, `Target`) pub/sub over numbered/named channels with `SignalValid` output and chunk-unload hold safety.
- [ ] **High-Speed Memory (RAM / ROM Chip)**: Single 3x3 indexed storage chip (e.g., 64–256 typed cells, including `Target` refs) with GUI table editor and Create Clipboard support.
- [ ] **Sound Emitter**: Wireable `Active/Trigger`, `Pitch`, `Volume`, built-in sound presets (steam hiss, klaxon, sonar ping, stall warning, tones), Sable-projected audio position, and range/count/client-mute caps.
- [ ] **Brass Hologram Emitter (Holo-Projector)**: Client-side translucent 3D primitives (spheres, lines, arrows, planes, rings) *and* smooth 60 FPS animated block-model holograms (`Pos`, `Rot`, `Scale`, `Alpha`, `Color`) in local or world space with distance & frame budgets.
- [ ] **Wired HUD (Curios Visor / Aviator Monocle + EGP-Style Screen-Space HUD)**:
  - Dedicated wearable item (Curios soft-compat slot + helmet/offhand fallback, optionally acting as Create Engineer's Goggles too) linked to a **HUD Controller** chip (or Pod Controller).
  - Shares the **Wire Screen Widget Engine** (plus Create Clipboard copy/paste) to render custom screen-space flight HUDs directly on the player's viewport when linked/active.
  - **Safe Modded HUD Layer Toggling**: Uses NeoForge's official `RenderGuiLayerEvent.Pre` (zero Mixins, crash-safe) with a live layer picker of registered `ResourceLocation` HUD layers.
- [ ] **Camera Controller** *(best-effort late-phase feature)*: Remote hull/belly landing camera and periscope viewport switching for nearby/same-sublevel cameras while seated.
