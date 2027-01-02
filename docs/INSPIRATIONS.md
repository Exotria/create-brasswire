# Create: Brasswire — Design Inspirations & Clean-Room Lineage (`docs/INSPIRATIONS.md`)

> **Clean-Room Policy (`AGENTS.md` Pillar 8):** All code, textures, 3D models, sounds, and Ponder scenes in **Create: Brasswire** are authored 100% from scratch. This ledger tracks which games, mods, and tools inspired specific mechanics or UX ideas—both to preserve clear design lineage as Brasswire evolves its own identity and to guide our pre-release **Author Outreach & Courtesy Check** (`docs/ROADMAP.md`).
>
> **Maintenance Rule:** Whenever a new feature or mechanic draws inspiration from an external game, mod, or tool, add or update its entry here in the same commit.

---

## 1. Primary Pillars & Core Lineage

### 1. Garry's Mod — *Wiremod* *(Primary Inspiration #1)*
*The foundational inspiration for Brasswire's point-to-point typed wiring model and physical contraption toolbox.*
* **Core Wiring & Tooling:** Direct port-to-port named wiring, multi-mode **Brass Toolgun** (`Wire`, `Chip Placer`, `Chip Browser`, `Configure`, `Duplicator`, `Debugger/Trace`, `Ruler`, `Mass Inspector`, `Linker`), dyeable cables, and wire concealment.
* **Gates & Expression Logic:** Universal configurable `WireGateBlock` (arithmetic, comparison, logic, latches, timers, vectors, strings), **`Formula` Gate** ("E2-Lite" single-line expression evaluator), and `Mux` / `Demux` / `Sample-and-Hold`.
* **Sensors, Controls & Displays:** `Pod Controller` (seat inputs & telemetry), `Ranger + Laser 2.0`, `GPS`, `Entity & Spill Census` (Target Finder lineage), `WireScreen` & `WireTouchscreen`, **Declarative Vector Canvas** (EGP-inspired draw primitives without a scripting VM), `Oscilloscope`, `Camera Block` / `Periscope`, `Brass Hologram Emitter`, and `WireSpeaker` (Sound Emitter).
* **Actuators & World Utilities:** `Phase / Fading Block` (Fading Door lineage), Survival & Creative `Thrusters`, `Hoverball`, `Keep Upright`, `ApplyForce` / `ApplyAngForce`, `Precision Turrets`, `Wired Brass Winch`, and `Wireless Telemetry Transceivers`.

### 2. Media Molecule — *LittleBigPlanet 2* (and Garry's Mod *Check 'Em*)
*The primary inspiration for Brasswire's visual circuit-board ergonomics, timeline sequencing, and approachable contraption gadgets.*
* **3×3 Panel Ergonomics:** Compact surface-mounted micro-chips sharing a single board face (`WireGateBlock` 3×3 slots) with diegetic icons and minimal visual clutter.
* **State, Timing & Axis Micro-Gates:** One-hot `Selector` (2–8 exclusive state switch), Shuffle-Bag `Randomizer`, `0.0 → 1.0` `Ramp / Charge Timer` (including Charge & Drain), and `Direction / Axis Combiner`.
* **Sequencing & Rails:** **`CamSequencer`** (visual horizontal multi-track timeline with span bars, positional `Scrub`, and `Finished` chaining), **`SplineTrack`** (3D multi-waypoint spline track), **`Resonance Tag` & `Tag Sensor`** (named/colored spatial markers), and **`Camera Block` Spline Dolly & `LookAt`** cutscene rails.

### 3. *Create* & *Create Aeronautics / Sable*
*Host ecosystem and aesthetic spine—Brasswire is built as a Create-native nervous system rather than a competing tech mod.*
* **Kinetic & Logistics Integration:** `Harmonic Dynamo` (Create-linked magnetic field bus replacing FE/RF grids), `Wired Speed Regulator`, `Wired Stepper`, `Precision Servo`, **`Wired Linear Controller`**, **`Wired Filter Coupler`**, Survival **`Brass Flywheel Gyro`**, `Network Stock Link`, `Manifest Chip`, `Wired Stock Requester`, `Packager Route Writer`, and `Schematicannon` integration.
* **UX & Motion Conventions:** Riveted-brass aesthetic, Engineer's Goggles overlays, `ClipboardCloneable`, Wrench fallback, Ponder scenes, relative-offset wiring for moving Create Contraptions, and `SpaceTransform` parity across moving **Sable** physics sublevels.

### 4. Minecraft — *GreenStone Wire Mod* (1.2.5) & *I/O* (1.12)
*Early Minecraft point-to-point wiring heritage.*
* Compact surface-mounted logic gates, clean analog Redstone (`0–15`) bridges, and lightweight Minecraft-native point-to-point wiring UX.

### 5. *Voices of the Void*
*Primary inspiration for the Priority 5B exploration and signal-processing loop.*
* **`Resonant Dish` Signal-Cleaning Loop:** Sweeping azimuth/elevation for faint beacons, cleaning noisy/drifting/interfered waves in modular stages via the `Oscilloscope` (`Smoother`, `Multiply`, `Drift Blocker`, `Wave Generator` phase cancellation), ambient "Ghost Pings," triangulated underground anomaly hunting, and stamping decoded findings onto physical **Brass Punchcards**.

---

## 2. Contraption, Vehicle & Avionics Inspirations

### 6. *Stormworks: Build and Rescue*
* **Editable, Nestable `Etched Brass ICs`:** Baking circuits into compact sub-chips with custom named external pins, workbench re-editing, and bounded nesting depth.
* **Multi-Signal Bus Passthrough (`Optical Brass Conduit`):** Cleanly carrying named multi-wire groups across rooms and hulls without spiderweb clutter.
* **Vehicle Avionics & Flight Stability:** Body-frame IMU telemetry (**`AngVel`** pitch/yaw/roll rates + **`LocalVelocity`**) on `SableVehicleSensor`, `Brass Control Mixer`, multi-channel cockpit MFDs (Artificial Horizon PFD, Tactical Radar), and **Declarative Vector Canvas** widgets.
* **Docking & Hoists:** **`Electromagnetic Docking Coupler`** (Mag-All + Electrical Connector lineage: physical sublevel lock + cross-seam signal passthrough while mated) and **`Wired Brass Winch`**.
* **Wiring QoL:** **Multi-Drop Fan-Out** wiring (keeping a source active across multiple receiver clicks).

### 7. *Dreams* (Media Molecule)
* **`Priority Arbiter` (`Exclusive Gate`):** Clean ranked authority arbitration between competing controllers (e.g., Emergency Collision Avoidance > Manual Pilot > Autopilot).
* **Live "Action Recorder" Capture (`CamSequencer`):** Recording live human inputs from a `Pod Controller`, `Throttle`, or `XY_PAD` directly onto sequencer tracks for loop/trigger replay.
* **Subsystem `Enable (0/1)` Pin (`Etched Brass ICs`):** Turning an entire encapsulated sub-circuit on or off cleanly at `0` idle CPU cost with one wire.
* **Opt-In 1-Click Wire Splice:** Inserting a conditioning gate directly onto an existing hanging wire without tearing down both ends (gated behind an explicit Toolgun Settings toggle).

### 8. *From the Depths*
* **`Brass Control Mixer` (4×8 Signed Matrix):** Propulsion/actuator allocation matrix mapping 4 pilot axes (`Throttle`, `Pitch`, `Yaw`, `Roll`) onto 4–8 thrusters/servos with automatic peak-normalization and vehicle presets.
* **Local Action Groups:** Broadcasting a single command value to identically grouped actuators without wiring each one individually.

### 9. *Kerbal Space Program* (KAL-1000 & Avionics)
* **Keyframe Robotics & Curves:** Positional playhead scrubbing & continuous keyframe interpolation (`CamSequencer`) and draggable 1D transfer curves (**`Brass Curve / LUT Chip`**, `FloatCurve` lineage).
* **Vehicle Hardware & Ergonomics:** Survival **`Brass Flywheel Gyro`** (kinetic reaction-wheel attitude torque), **`Action Groups`**, and magnetic docking/staging separation (`Electromagnetic Docking Coupler`).

### 10. *Main Assembly*
* **`Brass Curve / LUT Chip`:** Tactile draggable 2–8 point 1D response-curve editor for nonlinear throttle/feedforward/gain scheduling.
* **Attitude & Modular Joints:** Survival gyro stabilization and detachable/dockable vehicle joints.

### 11. *Scrap Mechanic*
* **`Wired Linear Controller`:** Exact-extension analog positioning for linear actuators (Create Pistons, Gantries, and Rope/Elevator Pulleys).
* **Fast Multi-Drop Wiring:** Holding a source active while fanning out to multiple receivers.

---

## 3. Base, Factory & Signal-Processing Inspirations

### 12. *Barotrauma*
* **`Signal Check / Pattern Router` (`signal_check` & `string_split`):** Matching numbers or strings (exact/range/glob/safe-regex) and routing custom typed `TrueValue` / `FalseValue` outputs or capture groups without a scripting VM.
* **Industrial Diagnostics & Live Rewiring:** Fault/caution annunciator panels, live wire splicing (opt-in), and physical junction/isolation breakers (`Brass Terminal Post`).

### 13. *Stationeers*
* **Local `Batch Reader` & `Action Group Broadcaster`:** Aggregating `Sum`, `Avg`, `Min`, `Max`, and `Count` across identically labeled/tagged nodes on a local `Optical Brass Conduit` / `Brass Terminal Post` bus—and broadcasting one setpoint back to the entire group.

### 14. *Factorio*
* **Bitmask Pixel Matrix Widget (`8×8` / `16×16`):** Simple wire-driven lamp/pixel grids on `WireTouchscreen` for custom diagrams, gauges, and visual indicators.
* **Logistics Automation:** Single-pass inventory/manifest queries (`Network Stock Link` + `Manifest Chip`) and compact bus discipline.

### 15. *Oxygen Not Included*
* **Optional `[Adv]` `Bit Mask / Bit Unpack` Gate:** Reading and packing existing integer bitmasks (`Crafter`, `Chiseled Bookshelf`, `fault_latch`, `Annunciator Grid`) cleanly without formula hacks.
* **Signal Conditioning:** Distinct rising/falling/hold timing primitives (`pulse_extender`, `ramp_timer`, `hysteresis`).

### 16. *Logic World*, *Turing Complete* & *SHENZHEN I/O*
* **Bounded Sub-Circuit Encapsulation:** Reusable, nestable `Etched Brass ICs` (with strict depth & node caps) and clean external pin naming.
* **Signal Debugging Tools:** **Oscilloscope Single-Shot Trigger-Freeze** (threshold-triggered capture for studying fast transients) and **Pulse-Catcher** (~0.5s visual stretch for 1-tick pulses in live inspect & `Trace`).

### 17. Minecraft Modding Ecosystem (*Project Red*, *Super Circuit Maker*, *Integrated Dynamics*, *CC: Tweaked* / *OpenComputers*)
* **Compact Boards & Bundled Buses:** Single-block multi-chip circuit boards (`WireGateBlock` 3×3) and optional soft-compat `Bundled Bus Bridge` (*Project Red*).
* **World Introspection & Create Coupling:** Universal NBT/BlockState/Inventory inspection (`WireBlockReader`), dynamic **`Wired Filter Coupler`** (`ItemFilter` → Create Funnels/Chutes/Deployers), and optional unified `Computer Interface` soft-compat shims (*CC: Tweaked* / *OpenComputers*).

### 18. Aesthetic / Diegetic Silhouette References
* ***Half-Life 2* (Combine Prisoner Pod):** Silhouette inspiration for the vertical riveted **Brass Containment Pod** seat and `Emergency Recall Anchor` receiver (100% original riveted-brass Create model and textures).
