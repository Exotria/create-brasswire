# Create: Brasswire — Design Inspirations & Clean-Room Lineage (`docs/INSPIRATIONS.md`)

> **Clean-Room Policy (`AGENTS.md` Pillar 8):** All code, textures, 3D models, sounds, and Ponder scenes in **Create: Brasswire** are authored 100% from scratch. This ledger distinguishes between **primary direct inspirations**, **secondary direct inspirations**, **indirect mechanics surfaced during comparative AI design audits** *(unplayed by the author)*, and **original pragmatic design choices that independently overlapped with other works**, both to keep Brasswire's lineage honest and to guide our pre-release **Author Outreach & Courtesy Check** (`docs/ROADMAP.md`).
>
> **Maintenance Rule:** Whenever a new feature or mechanic draws inspiration from an external game, mod, or tool, add or update its entry here in the same commit.

---

## 1. Primary Direct Inspirations

### 1. Garry's Mod — *Wiremod* (& GMod *Catmull-Rom Cameras* Addon) *(Primary Inspiration #1)*
*The foundational inspiration for Brasswire's point-to-point typed wiring model and physical contraption toolbox.*
* **Core Wiring & Tooling:** Direct port-to-port named wiring, multi-mode **Brass Toolgun** (`Wire`, `Chip Placer`, `Chip Browser`, `Configure`, `Duplicator`, `Debugger/Trace`, `Ruler`, `Mass Inspector`, `Linker`), dyeable cables, and wire concealment.
* **Gates & Expression Logic:** Universal configurable `WireGateBlock` (arithmetic, comparison, logic, latches, timers, vectors, strings), **`Formula` Gate** ("E2-Lite" single-line expression evaluator), and `Mux` / `Demux` / `Sample-and-Hold`.
* **Cameras & Spline Rails (*Wiremod* + GMod *Catmull-Rom Cameras*):** `Camera Block` / `Periscope`, **`SplineTrack`** (3D Catmull-Rom waypoint spline chip), and **`Camera Block` Spline Dolly & `LookAt`** rails.
* **Sensors, Controls & Displays:** `Pod Controller` (seat inputs & telemetry), `Ranger + Laser 2.0`, `GPS`, `Entity & Spill Census` (Target Finder lineage), `WireScreen` & `WireTouchscreen`, **Declarative Vector Canvas** (EGP-inspired draw primitives without a scripting VM), `Oscilloscope`, `Brass Hologram Emitter`, and `WireSpeaker` (Sound Emitter).
* **Actuators & World Utilities:** `Phase / Fading Block` (Fading Door lineage), Survival & Creative `Thrusters`, `Hoverball`, `Keep Upright`, `ApplyForce` / `ApplyAngForce`, `Precision Turrets`, `Wired Brass Winch`, and `Wireless Telemetry Transceivers`.

### 2. *Create* & *Create Aeronautics / Sable*
*Host ecosystem and aesthetic spine—Brasswire is built as a Create-native nervous system rather than a competing tech mod.*
* **Kinetic & Logistics Integration:** `Harmonic Dynamo` (Create-linked magnetic field bus replacing FE/RF grids), `Wired Speed Regulator`, `Wired Stepper`, `Precision Servo`, **`Wired Linear Controller`**, Survival **`Brass Flywheel Gyro`**, `Network Stock Link`, `Manifest Chip`, `Wired Stock Requester`, `Packager Route Writer`, and `Schematicannon` integration.
* **UX & Motion Conventions:** Riveted-brass aesthetic, Engineer's Goggles overlays, `ClipboardCloneable`, Wrench fallback, Ponder scenes, relative-offset wiring for moving Create Contraptions, and `SpaceTransform` parity across moving **Sable** physics sublevels.

### 3. Minecraft — *GreenStone Wire Mod* (1.2.5) & *I/O* (1.12)
*Early Minecraft point-to-point wiring heritage.*
* Compact surface-mounted logic gates, clean analog Redstone (`0–15`) bridges, and lightweight Minecraft-native point-to-point wiring UX.

### 4. *Voices of the Void*
*Primary inspiration for the Priority 5B exploration and signal-processing arc.*
* **`Resonant Dish` Signal-Cleaning Loop:** Sweeping azimuth/elevation for faint beacons, cleaning noisy/drifting/interfered waves in modular stages via the `Oscilloscope` (`Smoother`, `Multiply`, `Drift Blocker`, `Wave Generator` phase cancellation), ambient "Ghost Pings," triangulated underground anomaly hunting, and stamping decoded findings onto physical **Brass Punchcards**.

---

## 2. Secondary Direct Inspirations

### 5. *Stormworks: Build and Rescue*
* **Editable, Nestable `Etched Brass ICs`:** Baking circuits into compact sub-chips with custom named external passthrough pins, workbench re-editing, and bounded nesting depth.
* **Multi-Signal Bus Passthrough (`Optical Brass Conduit`):** Cleanly carrying named multi-wire groups across rooms and hulls without spiderweb clutter.
* **Vehicle Avionics & Stability:** Body-frame IMU telemetry (**`AngVel`** pitch/yaw/roll rates + **`LocalVelocity`**) on `SableVehicleSensor`, `Brass Control Mixer`, multi-channel cockpit MFDs (Artificial Horizon PFD, Tactical Radar), and **Declarative Vector Canvas** widgets.
* **Docking & Hoists:** **`Electromagnetic Docking Coupler`** (Mag-All + Electrical Connector lineage: physical sublevel lock + cross-seam signal passthrough while mated) and **`Wired Brass Winch`**.
* **Wiring QoL:** **Multi-Drop Fan-Out** wiring (keeping a source active across multiple receiver clicks).

### 6. *Barotrauma*
* **`Signal Check / Pattern Router` (`signal_check` & `string_split`):** Matching numbers or strings (exact/range/glob/safe-regex) and routing custom typed `TrueValue` / `FalseValue` outputs or capture groups without a scripting VM.
* **Industrial Diagnostics & Live Rewiring:** Fault/caution annunciator panels, opt-in wire splicing, and physical junction/isolation breakers (`Brass Terminal Post`).

### 7. *Factorio*
* **Bitmask Pixel Matrix Widget (`8×8` / `16×16`):** Simple wire-driven lamp/pixel grids on `WireTouchscreen` for custom diagrams, gauges, and visual indicators.
* **Logistics Automation:** Single-pass inventory/manifest queries (`Network Stock Link` + `Manifest Chip`) and compact bus discipline.

### 8. *Scrap Mechanic*
* **`Wired Linear Controller`:** Exact-extension analog positioning for linear actuators (Create Pistons, Gantries, and Rope/Elevator Pulleys).
* **Fast Multi-Drop Wiring:** Holding a source active while fanning out to multiple receivers.

### 9. Media Molecule — *LittleBigPlanet 2* (& GMod *Check 'Em*)
* **State, Timing & Axis Micro-Gates:** One-hot `Selector` (2–8 exclusive state switch), Shuffle-Bag `Randomizer`, `0.0 → 1.0` `Ramp / Charge Timer` (including Charge & Drain), and `Direction / Axis Combiner`.
* **Sequencing & Spatial Markers:** **`Cam-Drum Sequencer`** (visual horizontal multi-track timeline with span bars, positional `Scrub`, and `Finished` chaining) and **`Resonance Tag` & `Tag Sensor`** (named/colored spatial markers).

### 10. Minecraft Modding Ecosystem *(Soft-Compat Bridges)*
* ***Project Red*:** Optional soft-compat `Bundled Bus Bridge` (`IBundledTile` / `IBundledEmitter`).
* ***CC: Tweaked* / *OpenComputers*:** Optional unified `Computer Interface` peripheral shims.

### 11. Aesthetic / Diegetic Silhouette Reference
* ***Half-Life 2* (Combine Prisoner Pod):** Silhouette inspiration for the vertical riveted **Brass Containment Pod** seat and `Emergency Recall Anchor` receiver (100% original riveted-brass Create model and textures).

---

## 3. Indirect / Comparative Design-Audit Inspirations *(Unplayed — via Gemini)*

> The titles below were **not** played directly by the author; specific high-leverage mechanics were surfaced during a comparative roadmap audit with Gemini and adapted cleanly to Brasswire's Create/brass identity.

### 12. *Dreams* (Media Molecule) *(Unplayed — via Gemini)*
* **`Priority Arbiter` (`Exclusive Gate`):** Ranked authority arbitration between competing controllers (e.g., Emergency Collision Avoidance > Manual Pilot > Autopilot).
* **Timeline Superset & Live "Action Recorder" (`Cam-Drum Sequencer`):** Typed track clips (`Number` / `String` / `Vec3` / `Pulse`), `Smooth` ease-in/out interpolation, Intro / Sustain-Loop / Outro regions, and live capture of `Pod Controller` / `Throttle` / `XY_PAD` inputs directly onto sequencer tracks for replay.
* **Subsystem `Enable (0/1)` Pin (`Etched Brass ICs`):** Toggling an entire encapsulated sub-circuit on or off cleanly at `0` idle CPU cost with one wire.
* **Opt-In 1-Click Wire Splice:** Inserting a conditioning gate directly onto an existing hanging wire (gated behind an explicit Toolgun Settings toggle).

### 13. *From the Depths* *(Unplayed — via Gemini)*
* **`Brass Control Mixer` (4×8 Signed Matrix):** Axis-to-actuator allocation matrix mapping 4 pilot axes onto 4–8 thrusters/servos with automatic peak-normalization and vehicle presets.
* **Local Action Groups:** Broadcasting a single command value to identically named actuators without 1-to-N spiderweb wiring.

### 14. *Kerbal Space Program* (KAL-1000 & Avionics) *(Unplayed — via Gemini)*
* **Response Curves & Keyframe Scrubbing:** Positional playhead scrubbing / interpolation (`CamSequencer`) and draggable 1D transfer curves (**`Brass Curve / LUT Chip`**, `FloatCurve` lineage).
* **Vehicle Hardware & Ergonomics:** Survival **`Brass Flywheel Gyro`** (kinetic reaction-wheel torque), **`Action Groups`**, and magnetic docking/decoupling (`Electromagnetic Docking Coupler`).

### 15. *Main Assembly* *(Unplayed — via Gemini)*
* **`Brass Curve / LUT Chip`:** Tactile draggable 2–8 point 1D response-curve editor for nonlinear throttle/feedforward/gain scheduling.
* **Attitude & Modular Joints:** Survival gyro stabilization and detachable/dockable vehicle joints.

### 16. *Stationeers* *(Unplayed — via Gemini)*
* **Local `Batch Reader` & `Action Group Broadcaster`:** Aggregating `Sum`, `Avg`, `Min`, `Max`, and `Count` across identically labeled/tagged nodes on a local `Optical Brass Conduit` / `Brass Terminal Post` bus—and broadcasting one setpoint back to the entire group.

### 17. *Oxygen Not Included* *(Unplayed — via Gemini)*
* **Optional `[Adv]` `Bit Mask / Bit Unpack` Gate:** Reading and packing existing integer bitmasks (`Crafter`, `Chiseled Bookshelf`, `fault_latch`, `Annunciator Grid`) cleanly without formula hacks.

### 18. *Logic World*, *Turing Complete* & *SHENZHEN I/O* *(Unplayed — via Gemini)*
* **Bounded Sub-Circuit Encapsulation:** Reusable, nestable `Etched Brass ICs` (with strict depth & flattened node caps) and clean external pin naming.
* **Signal Debugging Tools:** **Oscilloscope Single-Shot Trigger-Freeze** (threshold-triggered capture for studying fast transients) and **Pulse-Catcher** (~0.5s visual stretch for 1-tick pulses in live inspect & `Trace`).

---

## 4. Original / Pragmatic Design Choices That Independently Overlapped With Other Works

> *This is not an exhaustive list of original ideas in Brasswire—only specific pragmatic design choices that happened to overlap functionally with existing mods without being inspired by them.*

* **3×3 `WireGateBlock` Micro-Chip Panels:** A pragmatic Minecraft block-face density choice (fitting 9 compact modules onto a single block face to save room on ships and control walls)—not derived from *LittleBigPlanet 2* or *Super Circuit Maker*.
* **`WireBlockReader`:** Independent parallel design convergence rather than inspiration from *Integrated Dynamics*.
* **`Wired Filter Coupler`:** Organic extension of Brasswire's own first-class `PortType.ITEM_FILTER` (`MatchSpec`) directly into Create Brass Funnels, Smart Chutes, Filters, and Deployers.
