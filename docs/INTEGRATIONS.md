# Create: Brasswire — Vanilla & Cross-Mod Integrations Ledger (`docs/INTEGRATIONS.md`)

> **Purpose:** Single source of truth tracking every Vanilla, Create, Aeronautics/Sable, and third-party mod integration in **Create: Brasswire**—covering implementation status (`[x]` live vs. `[ ]` planned), registration mechanism, read-only output ports, curated writable input ports, and fault-quarantine / license rules.
>
> **Core Guardrails (`AGENTS.md` Pillars 1, 4 & 8):**
> * **Zero Mixins into Foreign Mods:** All integrations use official public APIs, NeoForge `BlockCapability` / `DataAttachment`, Events, Tags, and Data Maps.
> * **Read-Only Baseline + Curated High-Value Writable Ports:** Expose read-only telemetry broadly; only expose writable input ports for legitimate player/peripheral-facing controls (throttles, filters, target angles, speeds, control rods, sign text, enable switches)—never progression-bypassing internals.
> * **Crash-Proof Fault Quarantine & Dormant Wires:** Every optional mod bridge runs behind a per-module runtime circuit breaker (`LinkageError` / API guard + `disabledCompatModules` config). If an upstream mod update breaks an API, only that module goes **Quarantined**, existing wires become **Dormant (`COMPAT OFFLINE`)** without being pruned (emitting safe `0`/empty defaults and freezing downstream PIDs), and players receive at most one non-nagging 1-line chat summary per client session on login (`/brasswire compat`).

---

## 1. Architectural Spine & Priority Order

### 1.1 3-Tier `RegisterCapabilitiesEvent` Precedence (`ForeignBlockAdapters`)
1. **`EventPriority.NORMAL`:** Native Brasswire blocks (`ModCapabilities`) and any external mods registering `BrasswireCapabilities.WIRE_NODE` directly against our public API.
2. **`EventPriority.LOW`:** Dedicated Vanilla `1.21.1`, Create `6.0`, and optional third-party mod adapters (`VanillaBlockAdapters`, `CreateBlockAdapters`, `compat/*`).
3. **`EventPriority.LOWEST`:** Universal NeoForge capability & comparator fallbacks (`UniversalCapabilityWireNode`)—automatically covering any modded machine not given a bespoke adapter.

### 1.2 How Wire Storage Works Without Mixins
* **Read-Only Foreign Blocks (Foreign → Brasswire):** The receiving Brasswire chip owns the `WireConnection` in its own `BlockEntity` NBT (relative offset + `notifyNodeMoved` shift hook). The foreign block is untouched (`0` polling cost when unwired via `ForeignPollTracker`).
* **Writable Foreign `BlockEntity`s (Brasswire → Foreign):** Incoming `WireConnection`s are stored on the target `BlockEntity` via NeoForge `1.21.1`'s official **`AttachmentType<ForeignWireInputData>` (`DataAttachment`)** + a lightweight chunk-watch/delta S2C sync packet for client 3D cables and surface-snapped brass lugs (`VoxelShapeSmartAnchor` / `data/brasswire/anchors/*.json`). Rides along automatically in `BlockEntity` NBT across Create Contraptions, Create Schematics, and Sable sublevels, and survives intact on disk while a compat module is quarantined.
* **Stateless Non-`BlockEntity` Blocks (Lamps, Doors, Note Blocks):** Driven via Brasswire's 3×3 **`Analog Redstone Bridge`** (or adjacent coupler chips where needed).

---

## 2. Universal Fallbacks (Works on Any Mod Out of the Box)

| Status | Target / Capability | Mechanism | Read Ports (Outputs) | Writable Ports (Inputs) | Notes |
| :---: | :--- | :--- | :--- | :--- | :--- |
| `[x]` | **`Capabilities.EnergyStorage.BLOCK` (FE)** | `LOWEST` Universal `BlockCapability` | `Energy`, `MaxEnergy`, `FillRatio (0..1)` | *Read-only* | Subscription-polled only while wired. |
| `[x]` | **`Capabilities.FluidHandler.BLOCK`** | `LOWEST` Universal `BlockCapability` | `FluidId (Str)`, `Amount`, `Capacity`, `FillRatio (0..1)` | *Read-only* | Pairs with `WireScreen` Fluid Icon widgets. |
| `[x]` | **`Capabilities.ItemHandler.BLOCK`** | `LOWEST` Universal `BlockCapability` | `FillRatio (0..1)`, `TotalItems`, `EmptySlots` | *Read-only* | Deeper slot/NBT inspection via `WireBlockReader`; network queries via `Network Stock Link`. |
| `[x]` | **Generic `hasAnalogOutputSignal()`** | `LOWEST` Universal `BlockCapability` | `AnalogSignal (0..15)`, `Normalized (0..1)` | *Read-only* | Covers Cauldrons, Composters, Decorated Pots, Cake, Target Blocks & modded comparator blocks. |
| `[x]` | **Any Block / `BlockEntity` (`WireBlockReader`)** | 3×3 Brasswire Chip (`[High TPS]`) | `AttachedPos`, `Comparator`, `BlockName`, `BlockId`, Slot `ItemStack`, `FieldA..D` (4–5 Hz NBT/State picker) | `Slot` (index selector) | Universal escape hatch when no dedicated adapter exists. |

---

## 3. Vanilla Minecraft (`1.21.1`)

| Status | Block(s) | Mechanism | Read Ports (Outputs) | Curated Writable Ports (Inputs) | Notes |
| :---: | :--- | :--- | :--- | :--- | :--- |
| `[x]` | **Lever, Buttons, Comparator** | `LOW` `BlockCapability` | `Powered (0/1)`, `Power (0..15)`, `Normalized (0..1)` | *Read-only* | Direct Toolgun wiring onto stateless redstone controls. |
| `[x]` | **Pressure Plates, Weighted Plates & Detector Rail** | `LOW` `BlockCapability` | `Powered (0/1)`, `Power (0..15)`, `Normalized (0..1)` | *Read-only* | Pure `O(1)` `BlockState`/comparator reads; rich redstone-silent occupant, cart-type, passenger ID & track actuation lives on dedicated **`Brass Pressure Plate`**, **`Brass Tripwire Hook`** & **`Wired Brass Rail`** so adjacent doors/booster rails aren't prematurely powered. |
| `[x]` | **Crafter (`1.21`)** | `LOW` `BlockCapability` + Writable `DataAttachment` | `FilledSlots (0..9)`, `DisabledSlots (0..9)`, `OccupiedMask` (9-bit), `Triggered (0/1)`, `DisabledMask` | `DisableMask` (9-bit int via public `CrafterBlockEntity#setSlotState`) | Strict superset over read-only outputs; pairs with `[Adv]` `Bit Pack/Unpack` for multi-recipe single-Crafter lines. |
| `[x]` | **Sculk & Calibrated Sculk Sensor** | `LOW` `BlockCapability` | `LastVibrationFreq (0..15)`, `Active (0/1)` | *(Tuned via Analog Redstone Bridge)* | Pairs with `WireSculkSensor` (P4). |
| `[x]` | **Chiseled Bookshelf** | `LOW` `BlockCapability` | `LastInteractedSlot (0..5)`, `BookCount (0..6)`, `OccupiedMask` (6-bit) | *Read-only* | Secret-library logic & 6-bit punch/slot selectors. |
| `[x]` | **Jukebox & Vanilla Music Discs (`#c:music_discs`)** | `[x]` `LOW` Jukebox `BlockCapability` + `[x]` P3 **`Brass Phonograph / Record Lathe`** (`brass_phonograph`) | `[x]` Jukebox: `Playing`, `TrackId`, `TicksPlaying`; `[x]` Phonograph: `Out_1..4` (4-ch analog or Beat Envelope on `Out_1`), `Progress`, `Duration`, `Playing`, `Finished`, `TrackId`, `[Adv] SubCarrier` | `[x]` Phonograph: `Record`, `In_1..4`, `Play`, `Loop`, `Speed (-2..2)`, `Scrub (0..1)` | Polish duplicate dungeon `#c:music_discs` into `Resurfaced Vinyl Discs` via Create Sandpaper (or coal+honeycomb fallback) for `<2 KB` 4-ch analog recording; play rare Vanilla discs (`5`, `Relic`, `Creator`, `11`/`13`, `Pigstep`) for real audio + hidden Makers B-sides. |
| `[x]` | **Lectern** | `LOW` `BlockCapability` | `Page`, `TotalPages`, `BookTitle (Str)`, `HasBook (0/1)` | *Read-only* | Diegetic cockpit checklist / mode-selector books. |
| `[x]` | **Furnace / Blast Furnace / Smoker** | `LOW` `BlockCapability` | `BurnTime (Sec)`, `CookProgress (0..1)`, `Lit (0/1)` | *Read-only* | Smelter bank telemetry. |
| `[x]` | **Brewing Stand** | `LOW` `BlockCapability` | `BrewProgress (0..1)`, `Fuel (0..20)`, `Active (0/1)` | *Read-only* | Potion line automation. |
| `[x]` | **Beacon** | `LOW` `BlockCapability` | `Tier (0..4)`, `PrimaryEffect (Str)`, `SecondaryEffect (Str)`, `Active (0/1)` | *Read-only* | Pairs with `WireScreen` Effect Icon widgets. |
| `[x]` | **Beehive / Bee Nest** | `LOW` `BlockCapability` | `HoneyLevel (0..5)`, `BeeCount (0..3)`, `IsSedated (0/1)` | *Read-only* | Apiary automation without comparator clutter. |
| `[x]` | **Trial Spawner & Vault (`1.21`)** | `LOW` `BlockCapability` | `State (Str)`, `Ominous (0/1)` | *Read-only* | Arena / dungeon telemetry. |
| `[x]` | **Respawn Anchor** | `LOW` `BlockCapability` | `Charges (0..4)` | *Read-only* | Nether outpost charge watchdogs. |
| `[x]` | **Observer (`ObserverBlock`)** | P3 `LOW` `BlockCapability` (`POLL_FAST_TICKS = 2`) | `Powered (0/1)`, `ObservedBlock (Str)`, `[Adv] StageRatio (0..1)`, `[Adv] AtMaxStage (0/1)` | *Read-only* | Never drops 2-tick flashes; `O(1)` stage check on `pos.relative(FACING)` solves ripe-crop harvesting via classic Observer-facing-crop builds (zero wires on plants); crafts `Ranger + Laser 2.0`. |
| `[x]` | **Wooden & Hanging Signs (`SignBlockEntity`)** | Writable `DataAttachment` (`WritableForeignAdapters`) | `Text`, `Line_1_Out..Line_4_Out (Str)` | `Line_1..4 (Str)`, `Glowing (0/1)` | Live diegetic wooden workshop signs without glowing CRTs (respects waxed-sign lock). |
| `[x]` | **Bell & Hopper (`BellBlockEntity`, `HopperBlockEntity`)** | Writable `DataAttachment` (`WritableForeignAdapters`) | Bell `Ringing`; Hopper `FillRatio`, `TotalItems`, `EnabledState (0/1)` | Bell `Ring` (rising pulse); Hopper `Enabled (0/1)` | Clean wire-triggered station bells & hopper gating without torch towers. |

---

## 4. Base Create (`6.0.10+`)

| Status | Create System / Block | Mechanism | Read Ports (Outputs) | Curated Writable Ports (Inputs) | Notes |
| :---: | :--- | :--- | :--- | :--- | :--- |
| `[x]` | **Wrench, Clipboard, Goggles, Schematicannon** | Create Public Interfaces | Goggles live I/O (`IHaveGoggleInformation`) | Clipboard cloning (`ClipboardCloneable`); Schematicannon Tier 1–3 Blank Chip tallies (`ISpecialBlockItemRequirement`) | Built into `AbstractWireBlock` / `Entity`. |
| `[x]` | **Moving Contraptions (Trains, Bearings, Gantries, Pistons)** | `MovementBehaviour` + `ContraptionWireGraphHost` | Full relative-offset graph ticking & local wire rendering in motion | Interactive buttons/controls in motion (`MovingInteractionBehaviour`) | Shared `ChipSlotModule` runtime parity. |
| `[x]` | **Analog Lever & Valve Handle** | `LOW` `BlockCapability` | Lever: `Signal (0..15)`, `Normalized`; Valve: `Angle`, `Active`, `Speed` | *Read-only* | Direct cockpit/workshop input reads. |
| `[x]` | **Speedometer & Stressometer** | `LOW` `BlockCapability` | Speed: `Speed`, `AbsSpeed`, `[Adv] Moving`; Stress: `CurrentStress`, `MaxStress`, `StressRatio`, `Overstressed`, `[Adv] RemainingStress` | *Read-only* | Primary sensors for `Harmonic Dynamo` & `Precision Etcher` surge shedding. |
| `[x]` | **Encased Fan & Blaze Burner** | `LOW` `BlockCapability` | Fan: `RPM`, `AirFlowRange`, `IsPushing`; Burner: `HeatLevel (0..4)`, `BurnTime` | *Read-only* | Processing & boiler telemetry. |
| `[x]` | **Fluid Tank, Basin & Steam Boiler (`BoilerData`)** | `LOW` `BlockCapability` | `FillRatio`, `FluidId`, `BoilerLevel (0..18)`, `WaterSupply`, `HeatLevel`, `Active` | *Read-only* | Full steam-plant dashboards with zero Display Links. |
| `[x]` | **Mechanical / Windmill Bearing, Rope & Elevator Pulley** | `LOW` `BlockCapability` | Bearing: `Angle`, `Running`, `Assembled`; Pulley: `Extension`, `Moving` | *(Driven via `Wired Stepper`, `Precision Servo` & `Wired Linear Controller`)* | Static base-plate wire anchor overrides included. |
| `[x]` | **Item Vault, Factory Gauge & Stock Link** | `LOW` `BlockCapability` + `Network Stock Link` + `Wired Stock Requester` | Vault: `FillRatio`, `TotalItems`; Gauge: `StockCount`, `TargetCount`, `Satisfied`; Stock Link: `InStock`, `Craftable`, `Crafting` | Requester: `ItemFilter`, `Count`, `Address`, `Manifest`, `Request` | Shared 1-snapshot/sec `NetworkSnapshotCache` + Create 6.0 empty-summary cache guard. |
| `[x]` | **Packager / Repackager & Schematicannon** | 3×3 Controller Modules (`PackagerRouter`, `SchematicannonController`) | Packager: `CurrentAddress`, `Busy`, `QueuedPackages`; Cannon: `Status`, `Progress`, `MissingItem`, `FuelLevel`, `Running` | Packager: `Address`, `Trigger`, `ClearAddress`; Cannon: `Run`, `Pause`, `Stop` | Built-in `anchors/*.json` pins Schematicannon wires to static base plate. |
| `[x]` | **Redstone Link & Display Link** | `WireRedstoneLink` (block + 3×3) & `WireDisplaySource`/`Target` | Redstone Link `Received (0..15 / scaled)`, `Active`; Display Target `Text`, auto-parsed `Number`, `Valid`, `Updated` | Redstone Link `Send`; Display Source `In`, `Label` | Sable-aware wireless distance checks (`SpaceTransform`). |
| `[x]` | **Kinetic Shafts (RPM & Exact Angle)** | `Wired Speed Regulator`, `Wired Stepper`, `Precision Servo` | `ActualRPM` / `CurrentAngle`, `AtTarget`, `Moving`, `Overstressed`, `StressRatio` | `TargetRPM` / `TargetAngle`, `MaxRPM`, `MaxSU`, `Enable` | Quantized 4–5 Hz kinetic updates with instant stop/reverse bypass. |
| `[x]` | **Smart Observer & Threshold Switch** | P3 `LOW` `BlockCapability` | Smart Observer: `Powered (0/1)`, `Filter (ItemFilter)`; Threshold Switch: `Powered (0/1)`, `FillRatio (0..1)`, `CurrentLevel` | *Read-only* | Direct wire outputs from Create's belt/funnel/stockpile observers without an intermediate Redstone Bridge. |
| `[x]` | **Brass Funnel, Smart Chute, Filter & Deployer** | P3 `Wired Filter Coupler` (`chip:filter_coupler`, Tier 2 3×3 module via `FilteringBehaviour`) | `Applied (0/1)`, `CurrentFilter (ItemFilter)`, `TargetValid (0/1)` | `Filter (ItemFilter / MatchSpec / String)` + `Enable (0/1)` (4 Hz rate-limited; tag `MatchSpec` builds Create Attribute Filter; restores original filter on unwire/disable/removal) | Live recipe-switching assembly lines driven by `Punchcard Carousel` or `Manifest Chip`. |
| `[x]` | **Pistons, Gantries & Rope/Elevator Pulleys (Linear Pos)** | P3 **`Wired Linear Controller`** (`wired_linear_controller`, split-shaft) | `CurrentExtension`, `AtTarget`, `Moving`, `[Adv] ErrorBlocks` | `TargetExtension (Blocks)`, `MaxRPM`, `Enable`, `[Adv] Zero`, `[Adv] Invert` | Linear counterpart to `Wired Stepper`; reads live `LinearActuatorBlockEntity.offset` directly when coupled, with `rpm/512` integration fallback for Gantries. |
| `[x]` | **Rotational Speed Controller & Nixie Tube** | Writable `DataAttachment` (`WritableForeignAdapters`, `CompatQuarantine`-guarded) | Speed Ctrl: `Speed`, `Target`; Nixie: `CurrentText` | Speed Ctrl: `TargetRPM (-256..256)`; Nixie: `Text (Str)` | Direct single-wire RPM control & Display-Link-free text updates. |
| `[x]` / `[ ]` | **Create Trains (`Train Station` / `Track Observer` / Schedules)** | `[x]` `LOW` Read-Only `BlockCapability` + `[ ]` P5C Schedule/Dispatch hooks | `[x]` `TrainPresent (0/1)`, `TrainName (Str)`, `TrainSpeed` | `[ ]` Station `Hold / Depart`, `DestinationFilter (Str)` | Pairs with `Signal Check` & `Split-Flap / Station Board` screen mode. |
| `[x]` | **Cart Assembler & Minecart Coupling** | Writable `DataAttachment` (`WritableForeignAdapters`) + **`Wired Brass Rail`** `[Adv]` `Uncouple` | `Assembled (0/1)`, `RotationLocked (0/1)` (and `"create:contraption"` `CartType` on `Wired Brass Rail`) | Cart Assembler: `Assemble (0/1)`, `LockRotation (0/1)`; `Wired Brass Rail`: `[Adv] Uncouple (0/1)` | Automated shunting yards & contraption cart assembly without redstone bleeding into adjacent Powered/Activator Rails. |
| `[x]` | **Create Super Glue (`SuperGlueEntity`)** | **`Wired Shipyard Glue Nozzle & Assembler`** (`wired_shipyard_nozzle`, `IFluidHandler` + `shipyard_glue_fluids` Data Map) | `GluedBlocks`, `FluidAmount`, `FluidRatio`, `Fault`, `FaultReason` | `GlueTrigger`, `ClearGlue`, `CornerA/B` (Box) or `SeedPos` + `BoundsMin/Max` (Recursive) | Fenced inside Drydock Bounding Box (dirt/grass farms work safely; aborts on box-edge leak or `#brasswire:unmovable`/`recursive_glue_deny`); sprays `#c:slime` (`create_brasswire:liquid_slime`) or `#c:honey`. |
| `[x]` | **Create Ponder (`1.0.82`)** | `BrasswirePonderPlugin` + `BrasswirePonderScenes` | — | — | 3 tutorials registered via `PonderIndex.addPlugin`: *3×3 & Dynamo PID*, *Cockpit Flight Loop*, *Screen Spanning*. |

---

## 5. Create Aeronautics, Sable & Vehicle / Propulsion Addons

| Status | Mod (`modId` verified against JAR) | Mechanism | Read Ports (Outputs) | Curated Writable Ports (Inputs) | Notes |
| :---: | :--- | :--- | :--- | :--- | :--- |
| `[x]` | **Sable / Create Aeronautics Core** (`sable` via `sable-companion 1.6.0`) | Bundled `jarJar` API + `SableVehicleSensor` | `InSubLevel`, `Position`, `Pitch`, `Yaw`, `Roll`, `Velocity`, `Speed`, `SubLevel (Target)`, **`AngVel (Vec3)`**, **`LocalVelocity (Vec3)`** | *(Physics via Brasswire Thrusters, `Brass Flywheel Gyro`, `Docking Coupler`, `Wired Winch`, `Articulated Arm` Mode 2)* | Cross-sublevel physical wires forbidden by default; wireless & mated Docking Couplers enforced. |
| `[x]` / `[ ]` | **Create: Simulated / Aeronautics — `Physics Assembler` & `Honey Glue`** | `[x]` **`Wired Shipyard Glue Nozzle`** (`IFluidHandler` `#c:honey` nozzle) + `[ ]` Onboard `Physics Assembler` Writable `DataAttachment` | `AssembledSubLevel (Target)`, `GluedBlocks`, `FluidAmount`, `FluidRatio`, `Fault (0/1)`, `FaultReason (Str)` | Drydock: `GlueTrigger`, `Assemble`, `SeedPos / TargetPos`, `BoundsMin/Max`, `CornerA/B`; Onboard: `Assemble`, `Disassemble` | Pipes raw `#c:honey`, fenced inside Drydock Bounding Box (`#brasswire:non_stick_pad` cradles + atomic leak abort so dirt/grass farms work safely) + honey-squirt visual & config toggles. |
| `[ ]` | **Create: Aeronautics — Offroad Module** *(Wheels, Tires, Suspension, Redstone Magnets)* | P5C Writable `DataAttachment` + `GadgetsDataBridgeBlock` | Wheel RPM, Slip/Contact, Current Steering Angle, Suspension Compression, Magnet Active | **Wheel Mounts & Tires:** `SteeringAngle`, `DriveThrottle`, `Brake`, `SuspensionHeight` / `Stiffness`; **Magnet:** `Strength` | Direct wired car/rover/landing-gear chassis control. |
| `[ ]` | **Create Aeronautics: Gadgets & Gizmos (`2.0+`)** (`gadgetsngizmos`) | P5C `GadgetsDataBridgeBlock` (`Advanced Data Link`) + Writable `DataAttachment` | Joystick, Basic/Advanced Control Computer outputs, Gimbal/Servo angles, Ship Tracker telemetry | **Wired Suspension Springs / Struts**, **Thrusters / ION / RCS / Propulsion Boosters**, **Thruster Bearings & Gimbals**, Servo/Vector/Aileron Bearings, Smart Gearboxes, Physics Gantries | Full bidirectional bridge with G&G `2.0+` `Get Data` / `Set Data` payloads. |
| `[ ]` | **Create Propulsion: Simulated** (`createpropulsion`) | P5C Direct Writable `DataAttachment` (`IWireNode`) | `FuelRatio (0..1)`, `OxidizerRatio`, `Thrusting (0/1)`, plus read-only `Lidar` (`Distance`, `HitPos`) & `Hydropump` | **1×1 / 2×2×2 / 3×3×3 Liquid, Ion (FE) & Creative Thrusters** (`Throttle`), **RCS Thrusters**, **Vector / Liquid Vector / Creative Vector Thrusters** (`Throttle`, `Vector (Vec3)`, `Pitch`, `Yaw`) | Zero-clutter direct wiring from `Brass Control Mixer` & PIDs straight onto thruster hulls. |
| `[ ]` | **Create: Simulated Thrusters / Linked Thrusters / Aeronautics: Calibrated** | P5C Writable `DataAttachment` (where public API exists) + Native Redstone Bridges | `Thrusting`, `Fuel / RPM` telemetry (where public) | `Throttle (0..1)` (falls back cleanly to `Analog Redstone Bridge` / `Redstone Link Bridge` on redstone-only blocks) | Broad propulsion modpack coverage. |
| `[ ]` | **Create: Mechanical Drive & Aeronautics: Through Mud** | P5C Optional Soft-Compat Hooks | Track / Gearbox RPM, Tire Pressure, Suspension Travel | **Suspension Struts / Torsion Bars**, **Car Gearbox** stage, adjustable suspension / dozer blade angle (where public APIs allow) | Land-vehicle, tank & off-road modpack synergy. |
| `[ ]` | **Create: Radars (`5.0+`)** (`create_radar`) | P5C `RadarDataBridgeBlock` + Writable Mount `DataAttachment` | `TargetPos (Vec3)`, `TargetValid (0/1)`, `TargetDistance`, `TargetId (Str)` | Turret / Radar Mount `Yaw`, `Pitch`, `Fire` | Verified against `create_radar` `5.0+` NeoForge 1.21.1 public controller API. |
| `[ ]` | **Create Big Cannons** | P5C Writable `DataAttachment` / Bridge | `Pitch`, `Yaw`, `Loaded (0/1)`, `BreechOpen (0/1)`, `Cooldown` | Cannon Mount `TargetYaw`, `TargetPitch`, `Fire`, Autoloader `Trigger` | Pairs intentionally with player-built `Formula` / trig lead calculators. |

---

## 6. Storage, Logic, Computers & Media Mods

| Status | Mod | Mechanism | Read Ports (Outputs) | Curated Writable Ports (Inputs) | Notes |
| :---: | :--- | :--- | :--- | :--- | :--- |
| `[x]` / `[ ]` | **Applied Energistics 2 (`ae2`) & Refined Storage 2 (`refinedstorage`)** | `IStockNetworkBackend` (`Network Stock Link`) + P5C Read-Only Node Adapters | `InStock`, `Craftable (0/1)`, `Crafting (0/1)` via dynamic `Query (ItemFilter)` + shared 1 Hz `NetworkSnapshotCache`; P5C Energy/Channel/Controller health | *(Read-only stock queries; crafting requests gated safely)* | Replaces walls of single-item Level Emitters with one `Manifest Chip` + `Network Stock Link`. |
| `[x]` / `[ ]` | **Project Red (`1.21.1` NeoForge)** | `[x]` `ComputerInterface` 16-color `BusIn`/`BusOut` codec (`ComputerInterfaceLogic`) + `[ ]` `IBundledTile` / `IBundledEmitter` JAR shim | 16-color bundled cable channels (`white..black`, `0..65535`) | 16-color bundled cable write channels (`BusOut`) | Core 16-color bus bridge live; thin Project Red JAR capability shim deferred until optional Maven dependency is approved. |
| `[x]` / `[ ]` | **CC: Tweaked, OpenComputers: Rebooted & OC2** | `[x]` Unified **`Computer Interface`** Block (`computer_interface`) + `IComputerInterfacePeripheral` SPI + `[ ]` per-mod JAR shims | `In_1..In_8`, `[Adv] BusIn`, `readWireInput`, `drainWireEvents` | `Out_1..Out_8`, `[Adv] BusOut`, `writeWireOutput` (sanitized against `NaN`/`Infinity`/oversized strings; `32` writes/tick cap) | Core block & SPI live at `0` idle ticks; thin per-mod peripheral wrappers deferred until optional Maven dependencies are approved. |
| `[ ]` | **WATERMeDIA** | P5C `WireMediaPlayer` Screen Widget (`[High FPS]`) | `Time`, `Duration`, `Playing (0/1)`, `Ready (0/1)` | `URL (Str)`, `Play`, `Volume`, `Seek`, `Loop` | Strict server domain allowlist, client mute/budget cap, `SpaceTransform` sublevel audio distance fix, license audit before shipping. |
| `[ ]` | **Integrated Dynamics & Super Factory Manager** | P5C Read-Only / Pulse Capability Adapters | ID Variable/Reader value readouts; SFM manager status & tick pulse outputs | SFM external pulse-trigger hook (if public API present) | Clean coexistence in factory modpacks. |

---

## 7. Major Tech & Magic Mods (Read-Only Baseline + Curated Safe Actuators)

| Status | Mod | Mechanism | Read Ports (Outputs) | Curated Writable Ports (Inputs) | Notes |
| :---: | :--- | :--- | :--- | :--- | :--- |
| `[ ]` | **Extreme Reactors & Powah!** | P5C `LOW` `BlockCapability` (+ Writable Control Rod `DataAttachment` on ER) | Core/Fuel Temp, Casing Temp, Reactivity, `EnergyRatio`, Fuel/Waste mB, Steam output, `Active (0/1)` | **Extreme Reactors:** `Active / Scram (0/1)`, Control Rod `Insertion (0..100%)` (where public API permits) | Enables pure-hardware Brasswire PID reactor governors without ComputerCraft scripts. |
| `[ ]` | **Mekanism (& Mekanism: Generators)** | P5C `LOW` `BlockCapability` (+ Curated Fission SCRAM/Rate if public) | Chemical/Gas tank `FillRatio` & `GasId`, Machine progress/energy, Induction Matrix fill/IO rate, Fission/Turbine `Temp`, `Damage`, `BurnRate`, `CoolantRatio` | Curated `Enable` / Fission `Scram` & `BurnRate` (strictly via public API if exposed; otherwise read-only) | Pairs with `Master Caution / Fault Latch` + `Annunciator Grid` for reactor control rooms. |
| `[ ]` | **PneumaticCraft: Repressurized** | P5C `LOW` `BlockCapability` (+ Curated Tube/Cannon setters if public) | `Pressure (bar)`, `DangerPressure`, `Temperature`, Drone/Station status | Curated `RegulatorThreshold` or Air Cannon `Yaw`/`Pitch`/`Fire` (if public API exposed) | Natural thematic sibling to Create brass & pneumatics. |
| `[ ]` | **Immersive Engineering** | P5C `LOW` `BlockCapability` (+ Curated Breaker/Turret if public) | Multiblock `Active`, Energy/Fluid buffers, Arc Furnace electrode wear, Excavator mineral yield | Curated Redstone Breaker `Closed (0/1)`, Floodlight/Turret aim (where public API permits) | Industrial dieselpunk aesthetic match. |
| `[ ]` | **Ars Nouveau & Iron's Spells 'n Spellbooks** | P5C Read-Only `BlockCapability` | Source Jar `FillRatio (0..1)` & `Source`, Arcane Core / Imbuement / Cauldron progress | *Read-only* | Magitech gauge dashboards. |
| `[ ]` | **Thaumaturge (`Leclowndu93150/Thaumaturge`)** | P5C **Strictly Read-Only** (`compileOnly` API, **ARR License Guard**) | Aspect container `AspectId (Str)` & `Amount`, Crucible/Alembic pressure or stability readouts | *Strictly Read-Only* | **`AGENTS.md` Pillar 8 ARR Warning:** Never bundle, shade, or copy any Thaumaturge code, aspect icons, or textures. |

---

## 8. UI, World-Editing, Wearable & Team Ecosystem

| Status | Mod | Mechanism | Role in Brasswire |
| :---: | :--- | :--- | :--- |
| `[x]` | **Jade** (`jade`) *(+ planned WTHIT parity)* | `compat/jade/*` Plugin | Live port/value inspection tooltips, custom `getInspectTitle(slot)` chip labels, and `COMPAT OFFLINE` / `UNLOADED` status badges. |
| `[x]` | **JEI** (`jei`) *(+ EMI compatibility)* | `compat/jei/*` Plugin | Chip/item documentation pages, `ItemDocsCoverageTest` enforcement, and `Manifest Chip` recipe transfer seeding. |
| `[x]` / `[ ]` | **Cutaway** & Block-Moving Mods | `[x]` `BrasswireAPI.notifyNodeMoved` / `notifyNodesMoved` + `[ ]` P5C seam-view wire rendering | Shifts relative `sourceOffset`s cleanly when blocks move; over-stretched wires turn crimson & inactive instead of snapping. |
| `[ ]` | **Curios API** | P5A Soft-Compat Wearable Slots | Hosts strictly info-tech/utility gear: `Brass Transponder` (opt-in telemetry kill-switch), `WireHUD` Aviator Monocle/Visor, `Variometer`, `Phase-Shift Harness`. |
| `[ ]` | **FTB Teams** *(+ Vanilla Scoreboard Teams)* | P5B Optional Soft-Hook | Toggleable convenience shortcut for co-op `HeadID` Automaton progression scoping (physical `WireHUD` / `Replica Head` linking works standalone without it). |
