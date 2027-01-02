# Create: Brasswire — Technical Design Document

**Version:** 1.1 (Pre-Implementation Baseline Specification)  
**Target:** Minecraft `1.21.1` · NeoForge `21.1.x` · Java `21`  
**Mod ID:** `create_brasswire` · **Base Package:** `com.exotria.createbrasswire`  
**Repository:** `Exotria/create-brasswire` (Private)  

> [!IMPORTANT]
> **Living Spec Precedence (`docs/ROADMAP.md` v17+ Supersedes v1.1):**  
> This document captures the initial v1.1 pre-implementation baseline. Wherever evolved invariants differ, **[`docs/ROADMAP.md`](ROADMAP.md)** is authoritative—specifically: (1) the **7-type v17 `PortType` model & color palette** (`Brass` = Number, `Cyan` = String, `Emerald` = Vec3, `Amber` = ItemFilter, `Crimson` = LogBuffer, `Violet` = Target, `Silver` = Any), (2) the **3×3 multi-module `WireGateBlock` panel** (`slots 0..8`) with **Tier 1–3 Blank Chip** substrates and polymorphic `ChipSlotModule` composition, (3) **`BlockCapability`-backed foreign block adapters** with subscription-driven zero-waste polling, and (4) **`allowCrossSubLevelPhysicalWires = false` by default** (enforcing wireless bridges across moving Sable sublevels).

---

## 1. Overview, Goals & Non-Goals

**Create: Brasswire** is a point-to-point typed signal, logic, and analog telemetry addon for **Create 6.0** on Minecraft `1.21.1` (NeoForge), designed natively around Create's aesthetic, tooling, moving contraptions, and the **Create Aeronautics / Sable** physics sublevel ecosystem.

Inspired historically by tactile wiring and visual logic systems such as Garry's Mod's *Wiremod* and *Check 'Em*, Media Molecule's *LittleBigPlanet 2*, and Minecraft's *GreenStone Wire Mod* (1.2.5) / *I/O* (1.12), Create: Brasswire delivers direct port-to-port wiring without forcing players to write scripts or manage bulky cable grids—while keeping visual clutter and server overhead tightly bounded.

### 1.1 Goals

- **Tactile Point-to-Point Typed Wiring:** Named `Input` and `Output` ports carrying `Number`, `String`, or `Vector3` signals, connected directly with a Wiring Tool and rendered as dyeable catenary wires that automatically fade out and disappear at long/cross-sublevel distances.
- **Universal Configurable Wire Gate:** One `Wire Gate` block configurable to any arithmetic, comparison, logic, memory/time, string, or vector operation via a searchable GUI, with per-port constant overrides and Create Clipboard copy/paste.
- **Clean Analog Redstone (`0–15`) & Create 6.0 Links:** Non-self-feedback Redstone Bridge and Create Redstone Link bridge with exact `0–15` fidelity, built-in scaling, and hysteresis anti-chatter, plus bidirectional Display Link bridge (with numeric auto-parsing) and Stock/Logistics Link bridge.
- **Full Motion Support:** Circuits built with relative offsets and driven by a shared `WireGraphHost` engine so they run on **stationary world chunks**, **moving Create contraptions** (trains, bearings, gantries, pistons), and **Create Aeronautics / Sable sublevels**.
- **Sable Vehicle Telemetry:** A dedicated `Sable Vehicle Sensor` exposing global position, orientation (pitch/yaw/roll), and velocity.
- **Server-Safe & Anti-Pollution by Design:** Zero forced chunk loads, zero global `SavedData` sprawl, Redstone/lighting storm protection, hard configurable caps, and per-chunk/per-contraption budget circuit breakers.
- **Clean Soft-Compat Extensibility:** Optional runtime-loaded compatibility modules for *Create: Radars* (`5.0+` Data Link) and *Create Aeronautics: Gadgets & Gizmos* (`2.0+` Advanced Data Link).

### 1.2 Non-Goals (Explicitly Out of Scope)

- **CPU / GPU / SPU Emulation:** No virtual CPUs, GPUs, SPUs, RAM/HDD simulation, or assembly/binary interpreters.
- **Scripting VMs:** No embedded scripting languages (players wanting Lua already have *CC:Tweaked*).
- **Physics Actuators & Holograms:** No custom thrusters, wheels, gyros, hydraulic pistons, or holographic emitters (Create, Create Aeronautics, and Gadgets & Gizmos already own propulsion and physical actuation).
- **Multi-Loader Fabric/Forge Ports in v1:** Strictly targets Minecraft `1.21.1` NeoForge first, where Create 6.0 and Sable are actively maintained.

---

## 2. Target Platform & Dependency Matrix

### 2.1 Core Toolchain

| Component | Version / Coordinate | Notes |
| :--- | :--- | :--- |
| Minecraft | `1.21.1` | Target runtime |
| NeoForge | `21.1.x` | Mod loader (Java `21`) |
| Mod ID | `create_brasswire` | Package root `com.exotria.createbrasswire` |
| Gradle / Java | Java `21` | Matches MC 1.21.1 and NeoForge toolchain |

### 2.2 Required Build & Runtime Dependencies

#### Create 6.0 Ecosystem (`neoforge-1.21.1`)

Repositories:
```groovy
repositories {
    maven { url = "https://maven.createmod.net" }           // Create, Ponder, Flywheel
    maven { url = "https://maven.ithundxr.dev/snapshots" }  // Registrate
}
```

Dependencies:
```groovy
dependencies {
    implementation("com.simibubi.create:create-1.21.1:6.0.10-280:slim") {
        transitive = false
    }
    implementation("net.createmod.ponder:ponder-neoforge:1.0.82+mc1.21.1")
    compileOnly("dev.engine-room.flywheel:flywheel-neoforge-api-1.21.1:1.0.6")
    runtimeOnly("dev.engine-room.flywheel:flywheel-neoforge-1.21.1:1.0.6")
    implementation("com.tterrag.registrate:Registrate:MC1.21-1.3.0+67")
}
```

Production `neoforge.mods.toml` constraint:
```toml
[[dependencies.create_brasswire]]
modId = "create"
type = "required"
versionRange = "[6.0.10,6.1.0)"
ordering = "NONE"
side = "BOTH"
```

#### Sable Companion (Bundled via `jarJar`)

Repository:
```groovy
repositories {
    exclusiveContent {
        forRepository {
            maven { url = "https://maven.ryanhcode.dev/releases" }
        }
        filter { includeGroup("dev.ryanhcode.sable-companion") }
    }
}
```

Dependency:
```groovy
dependencies {
    jarJar(api("dev.ryanhcode.sable-companion:sable-companion-common-1.21.1:[1.6.0,)")) {
        version { prefer("1.6.0") }
    }
}
```

Sable Companion provides safe no-op defaults when Sable is not installed and automatically delegates to Sable when present at runtime.

### 2.3 Optional Soft-Compat Runtime Targets

| Mod | Minimum Target | Mod Presence Check | Purpose |
| :--- | :--- | :--- | :--- |
| **Create Aeronautics / Sable** | Sable `2.0.x` (via Companion `1.6.0`) | `SableCompanion` active | Sublevel transforms, distances, Vehicle Sensor, Offroad Wheels/Suspension |
| **Create: Radars** | `5.0+` (MC `1.21.1` NeoForge) | `ModList.get().isLoaded("create_radar")` | Radar Data Link endpoint bridge |
| **Create Aeronautics: Gadgets & Gizmos** | `2.0+` (MC `1.21.1` NeoForge) | Verified mod ID in Phase 4/5C | Advanced Data Link & Thrusters/Gimbals/Suspension bridge |
| **Create Propulsion: Simulated** *(+ Simulated/Linked Thrusters, Calibrated)* | MC `1.21.1` NeoForge | `ModList.get().isLoaded(...)` | Direct writable `IWireNode` adapters for Linear, Ion, RCS & Vector Thrusters |

> **Note:** Optional compat modules are never referenced directly from core classes. They are instantiated strictly behind `WireCompatModule` after verifying `ModList.get().isLoaded(...)` so missing addons never cause `ClassNotFoundException` or `NoClassDefFoundError`.

### 2.4 Licensing & Asset Independence

Create uses a **dual license** (`LICENSE.md` on `mc1.21.1/dev`):

- **Code License — MIT:** Permissive for building, linking against, and distributing addons targeting Create's APIs and Maven artifacts.
- **Assets License — All Rights Reserved (ARR):** Applies strictly to `./src/main/resources/assets/` (Create's textures, models, sounds, and related art assets).

**Create: Brasswire Compliance Rules:**
- Ship **100% original** textures, models, sounds, localization files, and Ponder scenes—never copy or derive directly from Create's `src/main/resources/assets/` directory.
- Include a clear **unofficial addon disclaimer** in `README.md`, `neoforge.mods.toml`, and store listings stating that Create: Brasswire is not affiliated with or endorsed by The Create Team / The Creators of Create.

---

## 3. Typed Signal Model (`WireValue`)

Every port carries a strongly typed, immutable `WireValue` represented as a Java 21 `sealed interface`.

```java
public sealed interface WireValue permits NumberValue, StringValue, VectorValue {
    PortType type();
    boolean asBoolean();
    double asNumber();
    String asString();
    Vec3d asVector();
    String formatCompact();
}
```

### 3.1 Value Types

| Type | Record | Default | Color (HUD & Port) |
| :--- | :--- | :--- | :--- |
| `NUMBER` | `NumberValue(double value)` | `0.0` | Emerald / Green (`#4ADE80`) |
| `STRING` | `StringValue(String value)` | `""` | Amber / Gold (`#FBBF24`) |
| `VECTOR` | `VectorValue(double x, double y, double z)` | `(0, 0, 0)` | Sky Blue (`#38BDF8`) |

### 3.2 Coercion & Safety Rules

- **Numeric Sanitization:** `NumberValue` and `VectorValue` compact constructors sanitize `Double.isNaN(v)` and `!Double.isFinite(v)` to `0.0`. No `NaN` or `Infinity` may ever enter the wire graph, preventing cascading corruption across smoothers, PIDs, and display strings.
- **Truthiness (`asBoolean()`):**
  - `NumberValue`: `value != 0.0` (optional epsilon only in comparison gates).
  - `StringValue`: `!value.isEmpty()`
  - `VectorValue`: `(x * x + y * y + z * z) != 0.0`
- **Cross-Type Conversion:**
  - `NUMBER` → `STRING`: `formatCompact()` (strips trailing `.0`, caps significant decimals to keep UI clean).
  - `NUMBER` → `VECTOR`: `(v, v, v)` only when explicitly requested by a gate/tool; wires themselves enforce type compatibility or explicit coercion flags.
  - `STRING` → `NUMBER`: `Double.parseDouble(trimmed)` returning `0.0` on failure (explicit parsing lives in `ParseNumber` gate and `WireDisplayTargetBlock`).
  - `VECTOR` → `NUMBER`: Euclidean length `sqrt(x² + y² + z²)`.
  - `VECTOR` → `STRING`: `"(x, y, z)"` compactly formatted.
- **String Length Cap:** `StringValue` truncates payloads exceeding a configurable limit (default `1024` chars) to protect packet sizes and NBT saves.
- **Deterministic Serialization:**
  - **Disk / NBT / DataComponents:** Mojang `Codec<WireValue>` (tagged union via `type` discriminator field).
  - **Networking:** NeoForge `StreamCodec<FriendlyByteBuf, WireValue>` using a 1-byte type tag followed by raw `double` / UTF string / three `double`s.

---

## 4. Wire Graph, Relative Storage & Propagation Engine

### 4.1 High-Level Architecture

```mermaid
flowchart TB
    subgraph Core["Shared Core Engine (Pure Java / Minimal MC Deps)"]
        WV["WireValue (Number | String | Vector)"]
        IN["IWireNode & PortSpec"]
        WG["WireGateOp Registry"]
        WGH["WireGraphHost (Queue, Cycle Defer, Budgets)"]
        WV --> IN
        WG --> IN
        IN --> WGH
    end

    subgraph Hosts["Runtime Host Implementations"]
        LH["LevelWireGraphHost (World Chunks + Sable Sublevels)"]
        CH["ContraptionWireGraphHost (Moving Create Contraptions)"]
    end

    subgraph Bridges["I/O & Integration Layer"]
        RS["Analog Redstone Bridge (0-15)"]
        CR["Create 6.0 (Display / Redstone / Stock Links)"]
        SB["Sable Vehicle Sensor"]
        OP["Soft-Compat (Radars 5.0 / Gadgets & Gizmos 2.0)"]
    end

    WGH <--> LH
    WGH <--> CH
    LH --> RS
    LH --> CR
    LH --> SB
    LH --> OP
    CH --> CR
```

### 4.2 Ports & Node Interface

Every wire-capable block or contraption actor exposes ports via `IWireNode`:

- `PortSpec(String id, Component displayName, PortDirection direction, PortType type, WireValue defaultValue)`
- `PortDirection`: `INPUT` | `OUTPUT`
- `PortType`: `NUMBER` | `STRING` | `VECTOR` | `ANY` (for polymorphic gates like `Mux2` or `WireIndicatorBlock`)
- `IWireNode` methods:
  - `List<PortSpec> getPorts()`
  - `WireValue getOutputValue(String portId)`
  - `void onInputChanged(WireGraphHost host, String inputPortId, WireValue value)`
  - `void evaluate(WireGraphHost host)` (computes outputs from resolved input values)
  - `Map<String, WireConnection> getInputConnections()`

### 4.3 Relative Offset Storage & Transform Persistence

Wire connections are owned by the **receiving (input) node** and stored as a **relative `BlockPos` offset**, matching the convention used by Create's own `DisplayLinkBlockEntity.targetOffset`:

```java
public record WireConnection(
    BlockPos sourceOffset,      // sourcePos.subtract(selfPos) in LOCAL frame
    String sourcePort,
    int colorRgb,               // dyeable wire tint
    WireLinkMode linkMode,      // LOCAL_RELATIVE | CROSS_FRAME
    @Nullable ResourceKey<Level> dimension, // used only for CROSS_FRAME
    @Nullable BlockPos absoluteSourcePos    // used only for CROSS_FRAME
) {}
```

#### Why Relative Offsets?

1. **Create Schematics & Copy-Paste:** Relative offsets stay valid wherever a schematic is pasted.
2. **Create Contraption Assembly/Disassembly:** When a bearing, gantry, piston, or train captures blocks into local coordinates, `sourceOffset` remains valid immediately upon assembly and upon re-placement in the world.
3. **Sable Sublevel Assembly/Disassembly/Rotation:** Sublevel blocks live at arbitrary plot-grid coordinates; internal connections never reference world coordinates and never break when the airship flies across dimensions or rotates.
4. **Rotation Support:** All wire blocks implement Create's `TransformableBlockEntity` (and register a `StructureTransform` transform handler via Create 6.0's transform API). On rotation/mirror:
   ```java
   BlockPos rotatedOffset = transform.applyWithoutOffset(conn.sourceOffset());
   ```
   Directional blocks (buttons, redstone bridges, display bridges) rotate both their facing state and every stored `sourceOffset`.

### 4.4 `WireGraphHost` Abstraction

Both world blocks (including Sable sublevels) and moving contraption actors execute against the exact same propagation logic through `WireGraphHost`:

```java
public interface WireGraphHost {
    long getCurrentTick();
    @Nullable WireNodeHandle getNode(BlockPos pos);
    boolean isPositionLoaded(BlockPos pos);
    void scheduleDirty(BlockPos pos);
    void scheduleNextTick(BlockPos pos);
    void markNodeChanged(BlockPos pos); // NBT dirty + throttled client sync
}
```

| Implementation | Backing Store | Node Key | Lifetime |
| :--- | :--- | :--- | :--- |
| `LevelWireGraphHost` | Ephemeral in-memory attachment per `ServerLevel` | `BlockPos` (works transparently inside both main world and Sable sublevel plot grids) | Loaded world lifetime (periodic lazy sweep removes stale/unloaded refs) |
| `ContraptionWireGraphHost` | In-memory map attached to `AbstractContraptionEntity` / `Contraption` | Local contraption `BlockPos` | Active contraption lifetime (flushed to `MovementContext.blockEntityData`) |

### 4.5 Event-Driven Dirty-Queue Propagation & Cycle Safety

To prevent both tick spam on idle circuits and `StackOverflowError` / TPS lockups on feedback loops, propagation uses a **deduplicated FIFO dirty queue with per-tick cycle deferral and scoped budgets**:

```mermaid
sequenceDiagram
    participant Src as Source Node
    participant Host as WireGraphHost
    participant Queue as Dirty Queue (Tick T)
    participant Next as Next-Tick Queue (Tick T+1)
    participant Dst as Subscriber Node

    Src->>Host: Output changed (val != prev)
    Host->>Queue: Enqueue subscribers (if not already queued)
    loop While Queue not empty & budgets allow
        Queue->>Dst: Pop node
        alt Dst chunk/contraption is throttled or over budget
            Host->>Next: Defer Dst to Tick T+1+backoff (flag Throttled)
        else Dst already evaluated >= 1 time in Tick T
            Host->>Next: Defer Dst to Tick T+1 (1-tick cycle break)
        else First evaluation in Tick T
            Host->>Dst: Resolve inputs (or cached/constant fallback)
            Host->>Dst: Dst.evaluate(host)
            Dst-->>Host: If any output changed, enqueue Dst's subscribers
        end
    end
    Note over Queue,Next: At end of Tick T, swap eligible Next items into Queue for Tick T+1
```

#### Key Guarantees

- **Reverse Subscriber Index:** Each `WireGraphHost` maintains an ephemeral `Map<BlockPos, Set<SubscriberRef>>` mapping a source node to receivers listening to it. Rebuilt lazily when a receiving block entity loads (`onLoad()`), with periodic lazy sweeping to drop dead/unloaded entries. Zero duplicated disk state.
- **Deduplication:** A `Set<BlockPos>` tracks nodes currently queued so fan-in updates (e.g., both `A` and `B` of an `Add` gate changing in the same tick) evaluate the gate once.
- **Deterministic 1-Tick Feedback Deferral:** Any node re-enqueued after already evaluating during tick `T` is placed into `nextTickQueue` for tick `T + 1`. Self-oscillators (e.g., `NOT` wired to itself) oscillate cleanly at a controlled 10 Hz (20 TPS / 2 ticks) instead of crashing the server.
- **Global & Scoped Evaluation Budgets:** Configurable global cap (default `4096` evals/level/tick) **plus** per-chunk and per-contraption budgets (see Section 11.3) so a runaway build only slows down itself.
- **Chunk Unload Resilience:**
  - If `host.isPositionLoaded(sourcePos)` is `false` (remote endpoint unloaded across chunk border), the receiver **holds its last cached input value** (`lastReceivedValue` persisted in NBT) and **never deletes the wire** or force-loads the chunk.
  - When the remote chunk loads, `onLoad()` registers the endpoint and reconciles current values.
  - A wire is pruned **only** when the source position's chunk IS loaded and either no block entity exists there, it is not an `IWireNode`, or the named `sourcePort` no longer exists on that node.

---

## 5. Universal "Wire Gate" Block & Full Gate Specification

Logic and math operations live inside **one universal `WireGateBlock` + `WireGateBlockEntity`**, rather than 60+ individual blocks.

### 5.1 Block Behavior & Configuration UX

- **Orientation:** Wall, floor, or ceiling mountable (`AttachFace` + `Direction`), compact slab/box hitbox (similar to Create's Redstone Link / Pulse Repeater footprint) so gates sit cleanly on ship dashboards and machine walls.
- **Gate Picker GUI:** Right-clicking opens a clean, searchable, categorized screen listing all registered `WireGateOp` definitions with live port previews and short descriptions.
- **Constant Fallback Overrides:** Each input port on a gate can optionally be assigned a constant literal value used whenever no wire is attached to that port (e.g., wire `A` to a Speedometer and set `B = 60` directly on a `Divide` gate without placing a separate `ConstantValueBlock`).
- **Create Clipboard Copy/Paste:** Shift-right-click or right-click with Create's Clipboard copies the gate's `gateId`, constant input overrides, and custom label onto the clipboard and pastes it onto other `WireGateBlock`s (validating/clearing incompatible ports cleanly).
- **Dynamic Display:** Small front indicator LED glows when the primary output is truthy (without spamming blockstate light-level updates); optional label renders on inspection or via Create goggles.
- **Custom State Persistence:** Stateful gates (latches, counters, delays, PIDs) serialize their `CompoundTag` state cleanly inside the block entity and `MovementContext.blockEntityData` so state survives chunk unloads and contraption disassembly.

### 5.2 Complete v1 Gate Table

All gates are pure registered `WireGateOp` entries with declarative `PortSpec` arrays and deterministic `eval(GateContext)` functions.

#### Arithmetic

| Gate ID | Inputs | Outputs | Behavior |
| :--- | :--- | :--- | :--- |
| `add` | `A`, `B`, (`C`, `D` optional) | `Out` | Sum of inputs |
| `subtract` | `A`, `B` | `Out` | `A - B` |
| `multiply` | `A`, `B`, (`C`, `D` optional) | `Out` | Product of inputs |
| `divide` | `A`, `B` | `Out` | `B == 0 ? 0 : A / B` |
| `modulo` | `A`, `B` | `Out` | `B == 0 ? 0 : A % B` |
| `power` | `Base`, `Exp` | `Out` | `Math.pow(Base, Exp)` (sanitized) |
| `sqrt` | `A` | `Out` | `A < 0 ? 0 : Math.sqrt(A)` |
| `abs` | `A` | `Out` | `Math.abs(A)` |
| `negate` | `A` | `Out` | `-A` |
| `min` | `A`, `B` | `Out` | `Math.min(A, B)` |
| `max` | `A`, `B` | `Out` | `Math.max(A, B)` |
| `clamp` | `Value`, `Min`, `Max` | `Out` | Clamps `Value` to `[Min, Max]` |
| `round` | `A` | `Out` | `Math.rint(A)` |
| `floor` | `A` | `Out` | `Math.floor(A)` |
| `ceil` | `A` | `Out` | `Math.ceil(A)` |
| `sign` | `A` | `Out` | `-1`, `0`, or `+1` |
| `lerp` | `A`, `B`, `T` | `Out` | `A + (B - A) * T` |
| `remap` | `Value`, `InMin`, `InMax`, `OutMin`, `OutMax` | `Out` | Linear range mapping (safe if `InMin == InMax`) |
| `sin` | `Angle` (deg) | `Out` | `Math.sin(toRadians(Angle))` |
| `cos` | `Angle` (deg) | `Out` | `Math.cos(toRadians(Angle))` |
| `tan` | `Angle` (deg) | `Out` | `Math.tan(toRadians(Angle))` (sanitized) |
| `atan2` | `Y`, `X` | `Out` (deg) | `toDegrees(Math.atan2(Y, X))` |

#### Comparison

| Gate ID | Inputs | Outputs | Behavior |
| :--- | :--- | :--- | :--- |
| `equal` | `A`, `B`, `Epsilon` (default `1e-6`) | `Out` | `1` if `abs(A - B) <= Epsilon`, else `0` |
| `not_equal` | `A`, `B`, `Epsilon` | `Out` | Inverse of `equal` |
| `less` | `A`, `B` | `Out` | `1` if `A < B`, else `0` |
| `less_or_equal` | `A`, `B` | `Out` | `1` if `A <= B`, else `0` |
| `greater` | `A`, `B` | `Out` | `1` if `A > B`, else `0` |
| `greater_or_equal` | `A`, `B` | `Out` | `1` if `A >= B`, else `0` |
| `in_range` | `Value`, `Min`, `Max` | `Out` | `1` if `Min <= Value <= Max`, else `0` |

#### Logic

| Gate ID | Inputs | Outputs | Behavior |
| :--- | :--- | :--- | :--- |
| `and` | `A`, `B`, (`C`, `D`) | `Out` | `1` if all connected/non-default inputs truthy |
| `or` | `A`, `B`, (`C`, `D`) | `Out` | `1` if any input truthy |
| `xor` | `A`, `B` | `Out` | `1` if truthiness differs |
| `nand` | `A`, `B` | `Out` | Inverse of `and` |
| `nor` | `A`, `B` | `Out` | Inverse of `or` |
| `not` | `A` | `Out` | `1` if `A` falsy, else `0` |
| `mux2` | `Sel`, `A` (`ANY`), `B` (`ANY`) | `Out` (`ANY`) | Routes `B` if `Sel` truthy, else `A` |
| `mux4` | `Sel`, `In0`..`In3` (`ANY`) | `Out` (`ANY`) | Routes selected index (clamped `0..3`) |
| `demux` | `Sel`, `Value` (`ANY`) | `Out0`..`Out3` (`ANY`) | Outputs `Value` on selected port, default on others |

#### Memory & Time (Tick-Driven, Persistent State)

| Gate ID | Inputs | Outputs | Behavior |
| :--- | :--- | :--- | :--- |
| `sr_latch` | `Set`, `Reset` | `Out` | Set/Reset latch (Reset-dominant on tie) |
| `d_latch` | `Data`, `Clk` | `Out` | Captures `Data` on rising edge of `Clk` |
| `toggle_ff` | `Clk`, `Reset` | `Out` | Toggles `0/1` on rising edge of `Clk` |
| `counter` | `Inc`, `Dec`, `Reset`, `Step` (def `1`) | `Out` | Increments/decrements on rising edges |
| `delay_ticks` | `In` (`ANY`), `Ticks` (max `200`) | `Out` (`ANY`) | Ring-buffer delay line (capped to prevent RAM bloat) |
| `timer_oscillator` | `Run`, `IntervalTicks`, `Duty` | `Out` | Periodic pulse/square wave generator |
| `edge_detector` | `In` | `Rising`, `Falling`, `Changed` | 1-tick pulses on signal transitions |
| `pulse_extender` | `In`, `HoldTicks` | `Out` | Extends any pulse for `HoldTicks` ticks |
| `delta` | `In` | `Out` | `In - prevIn` per tick |
| `smoother` | `Target`, `Rate` (per sec) | `Out` | Rate-limited linear ramp toward `Target` |
| `pid_controller` | `Setpoint`, `Process`, `Kp`, `Ki`, `Kd`, `Reset`, `OutMin`, `OutMax` | `Out`, `Error`, `Integral` | Discrete PID with anti-windup clamping & derivative-on-measurement option |

#### String

| Gate ID | Inputs | Outputs | Behavior |
| :--- | :--- | :--- | :--- |
| `concat` | `A` (`STR`), `B` (`STR`), (`C`, `D`) | `Out` (`STR`) | String concatenation |
| `format` | `Template` (`STR`), `A`, `B`, `C` (`ANY`) | `Out` (`STR`) | Safe positional substitution (`{0}`, `{1}`, `{2}`) |
| `length` | `In` (`STR`) | `Out` (`NUM`) | Character length |
| `substring` | `In` (`STR`), `Start`, `End` | `Out` (`STR`) | Clamped safe substring |
| `contains` | `Haystack` (`STR`), `Needle` (`STR`) | `Out` (`NUM`) | `1` if substring found, else `0` |
| `parse_number` | `In` (`STR`), `Index` (def `0`) | `Out` (`NUM`), `Valid` (`NUM`) | Extracts `Index`-th numeric token (supports signs/decimals) |
| `number_to_string` | `In` (`NUM`), `Decimals` (def `2`) | `Out` (`STR`) | Fixed-precision formatted string |

#### Vector

| Gate ID | Inputs | Outputs | Behavior |
| :--- | :--- | :--- | :--- |
| `vec_compose` | `X`, `Y`, `Z` (`NUM`) | `Out` (`VEC`) | Constructs `(X, Y, Z)` |
| `vec_decompose` | `In` (`VEC`) | `X`, `Y`, `Z` (`NUM`) | Splits vector into components |
| `vec_add` | `A`, `B` (`VEC`) | `Out` (`VEC`) | Component-wise addition |
| `vec_sub` | `A`, `B` (`VEC`) | `Out` (`VEC`) | Component-wise subtraction |
| `vec_scale` | `Vec` (`VEC`), `Scalar` (`NUM`) | `Out` (`VEC`) | Scalar multiplication |
| `vec_length` | `In` (`VEC`) | `Out` (`NUM`) | Euclidean norm |
| `vec_normalize` | `In` (`VEC`) | `Out` (`VEC`) | Unit vector (`(0,0,0)` if zero length) |
| `vec_dot` | `A`, `B` (`VEC`) | `Out` (`NUM`) | Dot product |
| `vec_cross` | `A`, `B` (`VEC`) | `Out` (`VEC`) | Cross product |
| `vec_distance` | `A`, `B` (`VEC`) | `Out` (`NUM`) | Distance between two vectors |
| `vec_to_angles` | `In` (`VEC`) | `Pitch`, `Yaw` (`NUM`) | Direction vector → Euler pitch/yaw (degrees) |

---

## 6. Tools, Core I/O Blocks & Player UX

### 6.1 Wiring Tool (`WiringToolItem`)

- **Two-Step Linking Workflow:**
  1. Aim at the **receiver** node (`IWireNode`), scroll wheel cycles through its **Input** ports (rendered in a clean vertical HUD list next to the crosshair with type color badges), right-click selects the pending target input.
  2. Aim at the **source** node, scroll wheel cycles through compatible **Output** ports (incompatible types are dimmed/filtered unless coercion is supported), right-click finalizes the wire.
- **Unlinking & Clearing:**
  - Shift + right-click on a selected input port removes that wire.
  - Shift + right-click in air cancels a pending wire.
  - Right-click with empty target on a node holding a dye item (or offhand dye) tints the next wire created; default wire color is derived from the port type (`NUMBER` green, `STRING` amber, `VECTOR` blue) unless dyed.
- **Reach & Max Wire Length:** Computed using `SableCompanion.INSTANCE.distanceSquaredWithSubLevels(level, a, b)` against configurable server limits (default: `32.0` blocks max local wire length; `10.0` blocks tool reach; separate cap for `CROSS_FRAME` links).

### 6.2 Live Inspection HUD

- Looking at any `IWireNode` while holding the **Wiring Tool** or wearing **Create's Engineer's Goggles** renders a compact floating panel showing:
  - Block name & configured gate/mode label
  - **Inputs:** `[Type] Name: <live value> <- sourcePort` (or `[const: X]`)
  - **Outputs:** `[Type] Name: <live value>`
  - Status badges (`Unloaded Source`, `Deferred (Cycle)`, `Throttled`, `Rate Limited`, `On Contraption`, `Sublevel`)
- **Bandwidth Optimization:** Clients send `InspectSubscribePayload` only for the block they are currently looking at; the server pushes `InspectValuesPayload` snapshots at up to 5–10 Hz only to subscribed players (never broadcast globally).

### 6.3 Core I/O Blocks & Clean Analog Redstone (`0–15`)

| Block | Role | Ports | Configuration |
| :--- | :--- | :--- | :--- |
| **`ConstantValueBlock`** | Multi-slot static emitter | `Out1`..`Out4` (`NUMBER` / `STRING` / `VECTOR`) | Right-click GUI sets type, label, and literal value per slot |
| **`WireButtonBlock`** | Interactive trigger | `Out` (`NUMBER`) | Momentary (pulse duration) or Toggle mode; configurable `OnValue` / `OffValue` (works on contraptions via `MovingInteractionBehaviour`) |
| **`WireIndicatorBlock`** | Lamp & readout | `Value` (`ANY`), `Color` (`NUM` optional) | Lamp mode (emissive texture/overlay without light-level blockstate churn), Analog level bar (`0–15`), or Text/Numeric face readout |
| **`RedstoneBridgeBlock`** | Analog Redstone (`0–15`) ↔ Brasswire | In: `OutStrength` (`NUM`) · Out: `InStrength` (`NUM`), `InActive` (`NUM`) | See detailed Analog Redstone specification below |

#### `RedstoneBridgeBlock` — Clean Analog Redstone (`0–15`) Specification

Vanilla Redstone dust and Create's analog devices (Analog Levers, Aeronautics Throttle Levers, Threshold Switches, Nixie Tubes, comparators) rely on exact integer signal strengths from `0` to `15`. `RedstoneBridgeBlock` treats analog fidelity as a first-class requirement:

- **Non-Self-Feedback Directional Design:**
  - Configurable direction mode: **`Read` (Input Only)**, **`Write` (Output Only)**, or **`Directional Split`** (separate designated Input face and Output face, e.g., back = Input, front = Output).
  - Input polling strictly ignores the block's own emitted signal and excludes any face assigned to Output, preventing accidental self-latching or runaway feedback loops.
- **Full `0–15` Fidelity:**
  - **Input:** Reads exact `0–15` strength via `level.getSignal(neighborPos, side)` / `getBestNeighborSignal` (excluding own Output face). Includes a dedicated **Comparator mode** that reads a behind-block's `getAnalogOutputSignal(level, pos)` directly (works cleanly on chests, vaults, barrels, depots, tanks, and other comparator-aware blocks without placing an extra vanilla Comparator).
  - **Output:** Emits exact `0–15` integer strength via both `getSignal` (weak) and optional `getDirectSignal` (strong) only on configured Output face(s).
- **Built-In Scaling Modes (Input & Output Independently):**
  - **`RAW_0_15` (Default):** Exact 1:1 integer pass-through (output clamped to `[0, 15]` and rounded).
  - **`NORMALIZED_0_1`:** Maps `0.0–1.0` ↔ `0–15` (`strength = round(clamp(v, 0, 1) * 15)` / `value = strength / 15.0`).
  - **`CUSTOM_RANGE`:** Maps user-defined `[Min, Max]` ↔ `0–15` (safe when `Min == Max`).
- **Hysteresis / Deadband Anti-Chatter:**
  - Configurable analog output deadband (default `0.25` strength steps, settable to `0.0` for strict rounding). Once integer level `L` is emitted, the continuous signal must move by at least `0.5 + deadband` beyond `L` before transitioning to `L ± 1`. This eliminates jitter when noisy floating-point telemetry (such as airship pitch/velocity) hovers near a rounding boundary (e.g., `7.49 ↔ 7.51`).
- **Redstone Storm Protection:**
  - Calls `updateNeighborsAt` **only** when the final clamped integer `0–15` output actually changes.
  - Subject to the per-node Redstone output rate limiter (default `10` transitions/sec configurable cooldown; see Section 11.3).

---

## 7. Create 6.0 Link Integrations

All base Create integrations live in `compat/create` and use official Create 6.0 APIs.

### 7.1 Display Link Bridge (Bidirectional)

#### `WireDisplayTargetBlock` (Create → Brasswire)
- Registered in Create 6.0's `DisplayTarget` registry (`SimpleRegistry`).
- Receives lines pushed by any Create Display Link (Speedometer, Stressometer, Fluid Tank, Train Station, Threshold Switch, Stock/Factory Gauge, etc.).
- **Ports:**
  - `Text` (`STRING`): Configured line index (or joined lines).
  - `Number` (`NUMBER`): Auto-parsed numeric value from formatted Create strings (e.g., `"128 RPM"` → `128`, `"64.5%"` → `64.5`, `"-12 mB/t"` → `-12`). Configurable **token index** and optional **regex capture group** in the block GUI for complex multi-number lines.
  - `Valid` (`NUMBER`): `1` if numeric parse succeeded, else `0`.
  - `Updated` (`NUMBER`): `1`-tick pulse whenever a new Display Link update arrives.

#### `WireDisplaySourceBlock` (Brasswire → Create)
- Registered in Create 6.0's `DisplaySource` registry (`SimpleRegistry`).
- Any Display Link attached to this block can target Display Boards, Nixie Tubes, Signs, or Lecterns.
- **Ports:** `In` (`ANY`), `Label` (`STRING`, optional override).
- **Formatting:** Configurable static label prefix, decimal precision, and optional template string (e.g., `"{label}: {value} RPM"`).

### 7.2 Redstone Link Bridge

#### `WireRedstoneLinkBlock` (Create Wireless Redstone ↔ Brasswire)
- Hooks into `RedstoneLinkNetworkHandler` using `IRedstoneLinkable`.
- Supports Create's **2-item frequency slots** (copied/edited using Create's standard item-click interactions and wrench mode toggle for `TRANSMIT` / `RECEIVE`).
- **Ports:**
  - `Send` (`NUMBER`): Converted to `0–15` using the same scaling & hysteresis controls as `RedstoneBridgeBlock`.
  - `Received` (`NUMBER`): Exact `0–15` signal strength heard on the frequency (or scaled to `0.0–1.0` / custom `[Min, Max]`).
  - `Active` (`NUMBER`): `1` if received signal `> 0`.
- **Analog `0–15` Fidelity & Anti-Chatter:**
  - Shares the exact same **`RAW_0_15`**, **`NORMALIZED_0_1`**, **`CUSTOM_RANGE`**, and **Hysteresis / Deadband** configuration module as `RedstoneBridgeBlock`.
  - Suppresses redundant network transmissions when the clamped integer `0–15` level has not changed, and honors the per-node transition rate limiter.
- **Sable-Aware Range Check:** Evaluates wireless link range using `SableCompanion.INSTANCE.distanceSquaredWithSubLevels(level, a, b)` so transmitters in the main world and receivers on a flying Sable sublevel communicate accurately when within global range (avoiding raw plot-grid distance failures).

### 7.3 Stock / Logistics Link Bridge (Create 6.0)

#### `WireLogisticsBridgeBlock` (Create Logistics Network ↔ Brasswire)
- Uses Create 6.0's `LogisticallyLinkedBehaviour` and `LogisticsManager.getSummaryOfNetwork(...)`.
- Shares the standard Create logistics frequency UUID (linked by right-clicking an existing Stock Link / Stock Ticker before placing).
- **Filter Item Slot:** Selects the target item stack to monitor/request.
- **Output Ports:**
  - `Count` (`NUMBER`): Available count of the filtered item across the network.
  - `NetworkReady` (`NUMBER`): `1` when network summary has valid contributing links; `0` while warming up.
  - `ContributingLinks` (`NUMBER`): Value of `InventorySummary.getContributingLinks()` (or equivalent accessor).
- **Input Ports:**
  - `RequestCount` (`NUMBER`): Quantity to request (clamped to sane positive integer).
  - `Address` (`STRING`): Package destination address.
  - `Trigger` (`NUMBER`): Rising edge dispatches a stock request via `LogisticsManager.broadcastPackageRequest(...)` (cooldown-gated, e.g., minimum `20` ticks, to prevent accidental flooding from fast oscillators).

> [!IMPORTANT]
> **Guard Against Create 6.0's Empty-Summary Cache Pitfall:**  
> In Create 6.0 (`6.0.10`), `LogisticallyLinkedBehaviour.LINKS` is a `TickBasedCache(20, true)` refreshed by each Stock Link's `lazyTick()` every 10 ticks. Right after a chunk load or player reconnect, links may temporarily drop out of `LINKS` so `LogisticsManager.getSummaryOfNetwork(...)` returns an empty summary (reporting `0` stock) even though `GlobalLogisticsManager.getUnloadedLinkCount()` still reports `0`.  
> **`WireLogisticsBridgeBlock` must check `contributingLinks` before treating `0` as an empty inventory.** When `contributingLinks == 0` (and total links on the network > 0), set `NetworkReady = 0`, hold the last known `Count` value, and suppress auto-triggered requests until links report back in.

---

## 8. Moving Create Contraptions Support

Create contraptions (trains, mechanical bearings, gantry carriages, pistons, minecart contraptions) do **not** run live `BlockEntity` ticking. Instead, Create stores block states, NBT, and `MovementContext` actors inside an `AbstractContraptionEntity` / `Contraption`.

### 8.1 Registration

- **`WireMovementBehaviour`** implementing Create's `MovementBehaviour` is registered for every Brasswire block type (`WireGateBlock`, `ConstantValueBlock`, `WireButtonBlock`, `WireIndicatorBlock`, `RedstoneBridgeBlock`, `WireDisplaySourceBlock`, `WireDisplayTargetBlock`, `WireRedstoneLinkBlock`, `ContraptionSensorBlock`, etc.).
- **`WireMovingInteractionBehaviour`** implementing `MovingInteractionBehaviour` handles right-clicking `WireButtonBlock` (and optional manual gate triggers) while in motion.

### 8.2 `ContraptionWireNetwork` Lifecycle

```mermaid
flowchart LR
    A["Contraption Assembled"] --> B["Lazy Build from contraption.getBlocks()"]
    B --> C["Load Relative sourceOffsets & Cached State from BlockEntity NBT"]
    C --> D["Tick Once per Contraption per Server Tick"]
    D --> E["Sync Changed Outputs into MovementContext.blockEntityData"]
    E --> F["Render Wires in Local Space via renderInContraption"]
    D --> G["Contraption Disassembled"]
    G --> H["BlockEntities Restored with Intact Offsets & State"]
```

- **Keying:** One `ContraptionWireNetwork` per active `Contraption` instance, stored via a `WeakHashMap` (or attached data) so unloaded/discarded contraptions are garbage-collected automatically with zero memory leaks.
- **Single Tick Ownership:** Only the contraption's designated network owner ticks the `ContraptionWireGraphHost` once per server tick (not once per block actor), preventing redundant evaluations.
- **State Sync:** Dirty output values (e.g., indicator lamp states, display text, cached gate memory) are serialized back into `MovementContext.blockEntityData` at a throttled visual sync rate (`<= 5 Hz`) so disassembly restores live state and clients update smoothly without packet spam.
- **Cross-Contraption Redstone Links:** `WireRedstoneLinkBlock`'s `MovementBehaviour` registers a contraption-backed `IRedstoneLinkable` whose reported position is the live transformed `MovementContext.position` (projected out of any Sable sublevel if nested).
- **Display Links on Contraptions:** Contraption-local Display Sources/Targets evaluate directly inside the contraption's network tick and hand off text buffers cleanly to any co-located Display Link actor.
- **Optional `ContraptionSensorBlock`:** When mounted on a contraption, exposes `Speed` (`NUM`), `Velocity` (`VEC`), `Angle` (`NUM`, for bearings), `IsStalled` (`NUM`), and `IsMoving` (`NUM`).

### 8.3 Rendering in Motion

`WireMovementBehaviour.renderInContraption(...)` renders `LOCAL_RELATIVE` wires in the contraption's local transformed `PoseStack` (respecting the client's `wireVisibilityMode` and `wireVisualCutoff`), ensuring wires rotate and translate rigidly with trains, cranes, and bearings.

---

## 9. Create Aeronautics / Sable Sublevels Support

Sable sublevels run **real ticking chunks and real `BlockEntity`s** inside a distant plot grid coordinate space, transformed dynamically into the main world via a 3D `Pose3dc`.

### 9.1 Coordinate Frame Model

```mermaid
flowchart LR
    subgraph World["Main World Frame"]
        W1["World Node A (e.g. x=120, y=64, z=-40)"]
        RLW["World Redstone Link"]
    end

    subgraph Plot["Sable Sublevel Plot Grid"]
        S1["Sublevel Node B (plot x=20000010, y=64, z=20000005)"]
        S2["Sublevel Node C (offset = B - A_local)"]
        SENS["Sable Vehicle Sensor"]
        S1 -->|"LOCAL_RELATIVE offset (rigid, zero world coords)"| S2
        SENS -->|"logicalPose() -> Global Pos/Rot/Vel"| S1
    end

    RLW <-->|"distanceSquaredWithSubLevels(level, a, b)"| S1
    S1 -.->|"Optional CROSS_FRAME link (cable invisible past visual cutoff)"| W1
```

### 9.2 Policy: Same-Sublevel vs. Cross-Frame Links

| Link Scenario | Link Mode | Behavior & Visibility |
| :--- | :--- | :--- |
| **Same Sublevel → Same Sublevel** | `LOCAL_RELATIVE` | Stored strictly as `sourcePos.subtract(selfPos)`. Survives flight, rotation, teleportation, save/load, and assembly/disassembly. Rendered inside `subLevelAccess.renderPose()`, fading out cleanly past `wireVisualCutoff`. |
| **Sublevel ↔ World (Wireless)** | Redstone Link / Stock Link / Soft-Compat | Always supported and preferred for long-range vehicle links. Distance checks use `SableCompanion.INSTANCE.distanceSquaredWithSubLevels(level, a, b)`. |
| **Sublevel ↔ World / Sublevel ↔ Sublevel (Physical Wire)** | `CROSS_FRAME` (Optional) | Gated by server config `allowCrossSubLevelPhysicalWires`. Stores dimension + absolute plot position of source endpoint and checks global distance periodically without force-loading chunks. **Any cable whose global distance exceeds `wireVisualCutoff` (default `32` blocks) automatically becomes completely invisible** (no sky-spanning spaghetti cables), optionally showing tiny endpoint pin stubs only while holding the Wiring Tool or Engineer's Goggles. Breaks gracefully if stretched past the separate `maxCrossFrameLength` cap (default `48` blocks). |

### 9.3 `SableVehicleSensorBlock`

A dedicated block for airships, planes, submarines, and moving bases:

- Queries `SubLevelAccess access = SableCompanion.INSTANCE.getContaining(level, worldPosition)`.
- When `access != null`, reads `access.logicalPose()` and `access.lastPose()` (finite-difference velocity over 1 tick if direct velocity getter is absent):
  - `InSubLevel` (`NUMBER`): `1` if on a sublevel, `0` otherwise.
  - `Position` (`VECTOR`): Global world `(x, y, z)` of the sensor block.
  - `Pitch` (`NUMBER`): Degrees (`-90` to `+90`), extracted from pose orientation quaternion.
  - `Yaw` (`NUMBER`): Degrees (`-180` to `+180`).
  - `Roll` (`NUMBER`): Degrees (`-180` to `+180`).
  - `Velocity` (`VECTOR`): Global velocity in blocks/tick (or blocks/sec, configurable).
  - `Speed` (`NUMBER`): Scalar magnitude of `Velocity`.

> **API Verification Note:** Exact `SubLevelAccess` / `Pose3dc` method signatures beyond the documented `getContaining`, `isInPlotGrid`, `distanceSquaredWithSubLevels`, `projectOutOfSubLevel`, `logicalPose()`, `lastPose()`, and `renderPose()` will be verified directly against the downloaded `sable-companion-common-1.21.1-1.6.0.jar` during Phase 3 implementation.

---

## 10. Soft-Compat Addon Modules

All optional addon compatibility lives behind a clean SPI loaded at mod setup:

```java
public interface WireCompatModule {
    String modId();
    void registerCommon(IEventBus modBus);
    void registerClient(IEventBus modBus);
}
```

### 10.1 Create: Radars (`5.0+`) Module — `compat/radars`

- **Block:** `RadarDataBridgeBlock` (connectable via *Create: Radars*' `Data Link` / Network Controller).
- **Outputs (Radar → Brasswire):**
  - `TargetPos` (`VECTOR`): Global coordinates of currently selected target.
  - `TargetValid` (`NUMBER`): `1` when a target is actively locked.
  - `TargetDistance` (`NUMBER`): Distance from bridge/controller to target.
  - `TargetId` (`STRING`): Selected target identifier/type label.
- **Inputs (Brasswire → Radar Controllers / Mounts):**
  - `Yaw` (`NUMBER`): Desired turret/mount yaw angle (degrees).
  - `Pitch` (`NUMBER`): Desired elevation angle (degrees).
  - `Fire` (`NUMBER`): Truthy triggers fire signal when supported by the linked controller.

> **API Verification Note:** *Create: Radars* `5.0+` reorganized its public mount/network controller API (replacing legacy 4.9 paths). Exact class names, package paths, and Data Link registration hooks will be verified directly against the `create_radar` `5.0` NeoForge `1.21.1` JAR during Phase 4.

### 10.2 Create Aeronautics (Offroad) & Gadgets & Gizmos (`2.0+`) Module — `compat/gadgetsgizmos`

- **Block:** `GadgetsDataBridgeBlock` (adapter for *Gadgets & Gizmos*' `Advanced Data Link` / `Set Data` & `Get Data` bridges, plus soft-compat adapters for *Create: Aeronautics*' built-in Offroad vehicle blocks).
- **Inputs (Brasswire → Aeronautics / G&G Actuators):**
  - Maps `NUMBER` / `VECTOR` channels (`Ch0`..`Ch3`, `Vec`) into G&G's ranged/clamped numeric control payloads (Thrusters, ION Thrusters, RCS Thrusters, Thruster Bearings / Gimbals, Propulsion Boosters, Servo Bearings, Vector Bearings, Aileron Bearings, Smart Gearbox, Physics Gantries, and **Wired Suspension Springs / Struts**).
  - Bridges wired analog control into **Wheel Mounts & Tires** (steering angle, throttle/RPM drive, braking, and adjustable suspension height/stiffness) from *Create: Aeronautics* (Offroad module), plus optional soft-compat hooks for *Create: Mechanical Drive* (Suspension Struts, Torsion Bars, Tracks, Car Gearboxes) and *Create Aeronautics: Through Mud* (inflatable tires & adjustable suspension).
- **Outputs (Aeronautics / G&G Sensors & Controls → Brasswire):**
  - Reads numeric outputs from Joystick, Basic/Advanced Control Computers, gimbal/servo sensors, wheel/suspension telemetry, and Redstone Magnets into typed Brasswire output ports.

> **API Verification Note:** *Gadgets & Gizmos* `2.0+` updated its Advanced Data Link and Advanced Control Computer internals (including its own Display Link Input node). Exact mod IDs, class names, and Advanced Data Link / Offroad Wheel Mount API hooks will be verified directly against the NeoForge `1.21.1` JARs during Phase 4/5C.

### 10.3 Aeronautics Propulsion & Thruster Addon Modules — `compat/propulsion`

- **Direct Writable `IWireNode` Capability Adapters (Zero Mixins):** Registers writable `BrasswireCapabilities.WIRE_NODE` providers in `RegisterCapabilitiesEvent` (behind `ModList.get().isLoaded(...)` isolation) so players can wire Brasswire controllers (`Control Mixer`, PIDs, `Pod Controller`) directly onto third-party Aeronautics thruster blocks:
  - ***Create Propulsion: Simulated***: Linear Thrusters (1×1 / 2×2×2 / 3×3×3 liquid, Ion FE, Creative), RCS Thrusters, and **Vector / Liquid Vector / Creative Vector Thrusters** (`Throttle`, `Vector (Vec3)`, `Pitch`, `Yaw` inputs → `FuelRatio`, `Oxidizer`, `Thrusting` telemetry), plus read-only `Lidar` & `Hydropump` adapters.
  - ***Create: Simulated Thrusters***, ***Create: Linked Thrusters***, and ***Aeronautics: Calibrated***: Direct writable `IWireNode` adapters where public APIs expose thrust/power setters (falling back cleanly to Brasswire's native `Analog Redstone Bridge` / `Redstone Link Bridge` for strictly redstone-driven thruster blocks).

### 10.4 Writable Foreign `BlockEntity` Storage (`DataAttachment`) & Fault-Tolerant Quarantine

- **Zero-Mixin Writable Foreign Storage:** Incoming `WireConnection` maps on writable third-party `BlockEntity`s are persisted via a NeoForge `1.21.1` `AttachmentType<ForeignWireInputData>` attached directly to `BlockEntity` (riding along automatically in `BlockEntity` NBT across Create Contraptions, Schematics, and Sable sublevels) and synced to tracking clients via a lightweight chunk-watch/delta S2C payload for `WireLevelRenderer` cables and 3D surface-snapped brass lugs.
- **Runtime Circuit Breaker & Dormant Stubs:** Every optional `WireCompatModule` wraps startup, capability resolution, `poll()`, and `onInputChanged()` in a per-module `LinkageError` / runtime fault guard (plus server config `disabledCompatModules`). On fault, the module logs once and transitions to **Quarantined**: `LevelWireGraphHost` resolves blocks matching that mod's namespace to a **Dormant Stub `IWireNode`** (preserving wires on disk without pruning unless mined to air, outputting safe `0`/empty defaults, freezing downstream PIDs/integrators, and showing `COMPAT OFFLINE` badges), while notifying players at most once per client session on login (`notifyDegradedCompatOnJoin` + `/brasswire compat`).

---

## 11. Rendering, Visibility, Networking & Server Anti-Pollution

### 11.1 Catenary Wire Renderer & Distance Invisibility

Standard `BlockEntityRenderer`s are frustum-culled as soon as the owning block leaves the camera frustum, causing long wires to pop out of view.

- **Level Render Pass:** Register a client handler on NeoForge's `RenderLevelStageEvent` (`AFTER_TRANSLUCENT_BLOCKS` or `AFTER_PARTICLES`) iterating visible wire edges in a client-side spatial chunk cache.
- **Smooth Distance Fade & Invisibility Cutoff:**
  - Wires render at full opacity up to `wireFadeStart` (default `24.0` blocks).
  - Alpha fades smoothly to `0` between `wireFadeStart` and `wireVisualCutoff` (default `32.0` blocks).
  - **Completely Invisible Past Cutoff:** Any wire whose camera-to-midpoint distance **or** total global endpoint span (computed across Sable sublevels) exceeds `wireVisualCutoff` is skipped entirely—preventing distant cross-sublevel cables from drawing distracting lines across the sky.
  - **Optional Endpoint Stubs:** When a long/cross-sublevel wire is hidden, tiny connector pin stubs appear at each endpoint *only* while the player holds the Wiring Tool or wears Engineer's Goggles.
- **Client Visibility Modes (`wireVisibilityMode`):**
  - `NORMAL` (default): Renders nearby cables with distance fade; hides long/cross-sublevel cables.
  - `TOOL_ONLY`: Cables appear only while holding the Wiring Tool or wearing Engineer's Goggles.
  - `STUBS_ONLY`: Never renders hanging cables; displays color-coded endpoint pin stubs only.
  - `HIDDEN`: Disables all wire/stub geometry.
- **Per-Frame Render Cap:** Configurable `maxRenderedWiresPerFrame` (default `512`), prioritized by distance from camera.
- **Catenary Curve LOD:**
  - `< 16m`: 12 segments
  - `16m – 24m`: 6 segments
  - `24m – 32m`: 3 segments (fading out)
- **Dyeable & Flywheel-Friendly:** Per-wire RGB tint rendered via `VertexConsumer` batches (`RenderType.lines()` / thin quad strips) compatible with Flywheel instancing and shader packs.

### 11.2 NeoForge 1.21.1 `CustomPacketPayload` Table

| Payload | Direction | Purpose | Validation |
| :--- | :--- | :--- | :--- |
| `WireGraphSyncPayload` | S2C | Sends node's `WireConnection` map & active visual state (lamp/label) to tracking clients (throttled `<= 5 Hz`) | Chunk tracking |
| `GateConfigPayload` | C2S | Updates `WireGateBlockEntity` gate ID, constant input overrides, and custom label | Distance check (Sable-aware), permission check, `WireGateOp` ID whitelist, string cap |
| `ToolPortSelectPayload` | C2S | Commits pending input port / finalizes wire link / clears wire via Wiring Tool | Server re-validates both endpoints loaded, within reach/length caps (Sable-aware), fan-out cap, valid port names & type compatibility |
| `InspectSubscribePayload` | C2S | Subscribes/unsubscribes player to live HUD port snapshots for a single `BlockPos` (or contraption local pos) | Reach check; max 1 active subscription per player |
| `InspectValuesPayload` | S2C | Pushes compact formatted port snapshot (`5–10 Hz`, only when values changed) | Sent strictly to subscribed player |

### 11.3 Server Anti-Pollution Safeguards & Budgets

To keep multiplayer servers fast, clean, and grief-resistant even with heavy Create Aeronautics fleets and complex contraptions, five layers of defense are built into the core engine:

1. **Zero Forced Chunk Loads**
   - Brasswire **never** calls chunk-loading APIs to follow, evaluate, update, or prune wires. Unloaded remote sources simply hold their last cached value until their chunk naturally loads again.
2. **Zero Global `SavedData` Sprawl & Leak-Free Lifecycle**
   - Connection topology lives strictly on the receiving `BlockEntity`'s NBT (no global world `SavedData` file that grows forever or drifts out of sync when regions/sublevels are deleted).
   - In-memory reverse subscriber indexes in `LevelWireGraphHost` are ephemeral caches rebuilt lazily on `onLoad()`.
   - A periodic lazy sweep (e.g., every 200 ticks, bounded per-tick slice) removes stale/unloaded subscriber references so deleted/split Sable sublevels or discarded contraptions never leak memory or trigger zombie updates.
   - `ContraptionWireNetwork` instances are keyed via `WeakHashMap` and disappear automatically with their `Contraption`.
3. **Redstone & Lighting Storm Protection**
   - Change-only neighbor updates: `RedstoneBridgeBlock` calls `updateNeighborsAt` **only** when the final clamped integer `0–15` output actually changes.
   - Configurable per-node Redstone output rate limiter / debounce (default max `10` transitions/sec, i.e., `2`-tick minimum cooldown; shows `Rate Limited` in the HUD when triggered).
   - `WireIndicatorBlock` renders brightness/color changes via emissive textures/overlays rather than rapidly cycling blockstate light levels, preventing server/client relighting storms.
4. **Hard Server Caps & Per-Chunk / Per-Contraption Circuit Breakers**
   - `maxFanOutPerPort` (default `32`): Caps outgoing subscribers from any single output port.
   - `maxWireNodesPerChunk` (default `64`, optional `0` = unlimited): Prevents extreme chunk density.
   - Separate wire length caps: `maxLocalWireLength` (default `32.0`) vs. `maxCrossFrameLength` (default `48.0`), plus server toggle `allowCrossSubLevelPhysicalWires` (admins can disable physical cross-sublevel tethers and require wireless Redstone/Stock Links instead).
   - **Per-Chunk & Per-Contraption Evaluation Budgets:** Alongside the global cap (`4096` evals/level/tick), each chunk (default `128` evals/tick) and contraption (default `256` evals/tick) has its own budget. If a circuit repeatedly trips its budget, **only that chunk or contraption is throttled** (e.g., stepped down from `20 Hz` to `5 Hz`) and flagged with a `Throttled` badge in the inspection HUD—leaving the rest of the server unaffected.
5. **Packet, NBT & Input Hygiene**
   - On-demand inspection subscriptions only (max 1 per player); throttled visual-state sync (`<= 5 Hz`).
   - Hard caps on `StringValue` length (`1024` chars) and `delay_ticks` ring buffers (`200` ticks).
   - Strict `NaN`/`Infinity` sanitization, cooldown-gated Stock Bridge requests (`>= 20` ticks), and Sable-aware distance + permission checks on every C2S packet.

---

## 12. Package Layout, Testing Strategy & Phased Roadmap

### 12.1 Package Layout

```text
com.exotria.createbrasswire
├── CreateBrasswire.java               // @Mod entry point & event bus wiring
├── core
│   ├── value/                         // WireValue, NumberValue, StringValue, VectorValue, codecs
│   ├── port/                          // PortSpec, PortDirection, PortType, IWireNode
│   ├── graph/                         // WireConnection, WireLinkMode, WireGraphHost, LevelWireGraphHost, budgets/sweeper
│   ├── analog/                        // AnalogScaler (RAW_0_15, NORMALIZED, CUSTOM_RANGE, hysteresis, rate limiter)
│   └── gate/                          // WireGateOp, GateRegistry, category impls (Math/Logic/Mem/Str/Vec)
├── content
│   ├── tool/                          // WiringToolItem
│   ├── gate/                          // WireGateBlock, WireGateBlockEntity
│   ├── io/                            // ConstantValueBlock, WireButtonBlock, WireIndicatorBlock, RedstoneBridgeBlock
│   └── sensor/                        // ContraptionSensorBlock
├── client
│   ├── render/                        // WireLevelRenderer, fade/cutoff & visibility modes, Contraption wire renderer
│   ├── hud/                           // PortSelectorHud, LiveInspectHud
│   └── screen/                        // GatePickerScreen, ConstantValueScreen, BridgeConfigScreens
├── network/                           // CustomPacketPayload records & handlers
└── compat
    ├── WireCompatModule.java          // Conditional loader SPI
    ├── create/                        // DisplayTarget, DisplaySource, RedstoneLink, LogisticsBridge, MovementBehaviour
    ├── sable/                         // SableHelper (Companion wrappers), SableVehicleSensorBlock
    ├── radars/                        // Optional Create: Radars 5.0+ Data Link bridge
    └── gadgetsgizmos/                 // Optional Gadgets & Gizmos 2.0+ Advanced Data Link bridge
```

### 12.2 Testing Strategy

1. **Headless JUnit 5 Unit Tests (Pure Java — runs in milliseconds without Minecraft):**
   - `WireValue`: NaN/Infinity sanitization, truthiness, string truncation, cross-type coercions, round-trip formatting.
   - `AnalogScaler`: Exact `0–15` round-trip in `RAW_0_15`, `NORMALIZED_0_1`, and `CUSTOM_RANGE` modes; hysteresis deadband preventing `7.49 ↔ 7.51` chatter; degenerate `Min == Max` safety; transition rate limiter cooldowns.
   - `WireGateOp`: Exhaustive tests for every gate across all 6 categories (including division by zero, `remap` degenerate ranges, `PIDController` anti-windup, `delay_ticks` ring buffer wrap/cap, `parse_number` extraction on Create Display Link strings like `"128 RPM"` and `"64.5%"`).
   - `WireGraphHost` (mocked host):
     - Diamond fan-in deduplication (single evaluation per tick).
     - Direct cycle (`NOT` self-loop) defers 1 tick without stack overflow.
     - Per-chunk and per-contraption budget throttling slows down *only* the offending scope and surfaces the `Throttled` status flag.
     - Stale-subscriber lazy sweep removes dead/unloaded entries without leaking references.
     - Unloaded chunk holds last value and does NOT prune wire; loaded missing/incompatible block DOES prune wire.
   - `ContraptionWireNetwork` (mocked block map): Assembly transform rotation of `sourceOffset`s, multi-gate evaluation, state persistence round-trip.
2. **NeoForge GameTests (In-Engine Verification):**
   - Wiring Tool end-to-end link + unlink + dye + type filter + fan-out cap validation.
   - `RedstoneBridgeBlock`: exact `0–15` analog transfer, Comparator mode, non-self-feedback in Directional Split mode, and zero redundant neighbor updates when output level is unchanged.
   - Create Display Link round-trip (Speedometer → `WireDisplayTargetBlock` → `Add` gate → `WireDisplaySourceBlock` → Display Board).
   - Create Redstone Link analog `0–15` scaling, hysteresis, and Sable-aware range checks.
   - Create Stock Bridge `contributingLinks == 0` guard suppressing false `0`-stock orders.
   - Rotating Bearing contraption carrying a button → gate → indicator preserving relative wiring and state across assemble/rotate/disassemble.
   - Sable sublevel test (when Sable is present in test env): `SableVehicleSensorBlock` telemetry, distant wire invisibility past `wireVisualCutoff`, and Redstone Link range check.

### 12.3 Phased Implementation Roadmap

| Phase | Scope | Verification Criteria |
| :--- | :--- | :--- |
| **Phase 1: Core Engine & MVP** | Gradle/NeoForge `1.21.1` project, `WireValue`, `AnalogScaler`, `WireGraphHost`, `LevelWireGraphHost` (with budgets & lazy sweeper), `WireGateBlock` (core gates), `WiringToolItem`, `ConstantValueBlock`, `WireButtonBlock`, `WireIndicatorBlock`, `RedstoneBridgeBlock`, basic networking & HUD | All headless JUnit tests pass; `./gradlew build` succeeds; in-game stationary circuits & analog `0–15` I/O work with live inspection HUD |
| **Phase 2: Create 6.0 Links** | `WireDisplayTargetBlock` (auto-parse + regex), `WireDisplaySourceBlock`, `WireRedstoneLinkBlock` (analog `0–15` + scaling/hysteresis), `WireLogisticsBridgeBlock` (with `contributingLinks` guard), Create Clipboard config copy/paste, Engineer's Goggles HUD compat | Display Link, Redstone Link, and Stock Bridge GameTests pass against Create `6.0.10-280` |
| **Phase 3: Contraptions & Sable** | `TransformableBlockEntity` offset rotation, `WireMovementBehaviour`, `ContraptionWireNetwork`, `ContraptionSensorBlock`, `SableCompanion` `1.6.0` integration, `SableVehicleSensorBlock`, optional `CROSS_FRAME` links with distance invisibility cutoff | Verify `SubLevelAccess` 1.6.0 JAR signatures; Contraption assemble/rotate/disassemble GameTests pass; wire rendering respects visibility rules in contraptions and sublevels |
| **Phase 4: Optional Addon Soft-Compat** | `WireCompatModule` loader, `compat/radars` (`Create: Radars 5.0+`), `compat/gadgetsgizmos` (`Gadgets & Gizmos 2.0+`) | Verify both target JAR APIs directly; mod loads cleanly BOTH with and without each optional addon installed |
| **Phase 5: Polish & Release Prep** | Catenary level renderer with fade/cutoff/visibility modes/LOD/dyes/frame cap, remaining extended gates (`PID`, `Format`, full Vector suite), 100% original assets, recipes/loot tables/tags, Create Ponder scenes, config file & balancing | Full unit + GameTest suite green; clean multiplayer & dedicated server smoke test; zero Create asset copying confirmed |
