# Overnight Autonomous Run — Decisions & Sanity-Check Ledger (`docs/OVERNIGHT_DECISIONS.md`)

> **Purpose:** Records every design judgment call, default UX choice, ambiguity resolution, sanity-check cleanup, or deferred edge case made autonomously during the `2027-01-02` overnight `/goal` sprint so they can be reviewed quickly in one place.

## Run Rules & Guardrails
- **Autonomous Execution:** Work continuously through Priority 3 (and into Priority 4 if quota permits) in small, verified slices (`~1–6` files per commit) with **no interactive pauses or `ask_question` prompts** until quota cutoff.
- **Anti-Loss Sync (`origin/main`):** No other agents are running. Every green slice (`./gradlew test --daemon --console=plain` passing, plus batched headless `xvfb-run` client verification at UI milestones) is immediately committed locally, logged below, reflected in `AGENT_NOTES.md` (`Last Checkpoint` / `Next Up`) and `docs/ROADMAP.md`, and pushed to `origin/main`.
- **Hard `AGENTS.md` Boundaries Honored Strictly:**
  - Zero new third-party dependencies.
  - Zero new global keybinds.
  - Zero destructive Git/file commands and zero Mixins into third-party mods.
  - Strictly additive, backwards-compatible NBT / `DataComponent` serialization with safe defaults (if any item truly requires breaking an `Ask First` boundary, defer that sub-item here rather than silently breaking a guardrail).

## Planned Slice Queue (Priority Order)
1. **Cam-Drum Sequencer (`CamSequencer`) — Slices B, C & D** (`CamSequencerSlotModule`, 1-slot GUI Brass Punchcard cartridge + `[Adv]` `ProgramIn` / `In_1..4`, `CamSequencerScreen` `≤ 228px`, Slice D `[Adv]` Timeline superset: typed `Number`/`String`/`Vec3`/`Pulse` tracks, `Smooth` ease, Intro/Sustain-Loop/Outro).
2. **Priority 3 Micro-Gate & Quaternion Pack** (`priority_arbiter`, `signal_check`, `string_split`, `debounce_filter`, `synchronizer`, `signal_blocker`, `multi_stats`, `quat_compose` + 1-wire `Angles (Vec3)` support across Quaternion/Frame gates, `control_mixer`, `[Adv]` `bit_unpack` / `bit_pack`, procedural 32×32 sprites + `en_us.json` docs).
3. **Vanilla `Observer`, `Detector Rail` & Create `Smart Observer` / `Threshold Switch` Read-Only `IWireNode` Adapters**.
4. **Toolgun Wiring QoL & Signal Debugging Pack** (Multi-Drop Fan-Out, `[Auto-Match]` Pairing, Opt-In `Allow Wire Splice` [off by default], Pulse-Catcher).
5. **`Pod Controller` Cockpit Input Expansion** (`PrimaryClick`, `SecondaryClick`, `Scroll`, `[Adv]` `AuxKey` capture & `Seated Keybind Mode` + `[ESC]` release HUD notice).
6. **`Brass Curve / LUT Chip` (`curve_lut`)**.
7. **`Brass Phonograph / Record Lathe` & `Resurfaced Vinyl Discs`** (4-ch continuous analog recording/scratching + Vanilla Music Disc `SubCarrier` hook).
8. **`Wired Filter Coupler` & `Wired Linear Controller`**.
9. **`Brass Spline / Waypoint Track Chip` (`SplineTrack`)**.
10. **Remaining Priority 3 & Priority 4 Slices** (Tier 3 machines / `Etched Brass ICs` / `Optical Brass Conduit` / `WireScreen` upgrades / `Redstone-Silent Brass Pressure Plate, Tripwire & Wired Brass Rail` / `Target Inspector` / `Zone Census`, as far as quota reaches).

---

## Slice Decisions & Sanity-Check Log

### Slice B — `Cam-Drum Sequencer` (`CamSequencerSlotModule`, `CamSequencerNbt`, `MiniReadoutRenderer`)
- **Physical 1-Slot Punchcard Cartridge Without `HolderLookup.Provider` Churn:** `ChipSlotModule#saveModuleNbt(CompoundTag, boolean)` intentionally omits `HolderLookup.Provider`. Rather than changing the 25-module SPI signature, `CamSequencerSlotModule` stores `hasCartridge`, `cartridgeHighDensity` (Standard vs. High-Density Punchcard item), and `PunchcardData` via existing `PunchcardDataNbt`. This reconstructs the exact `ItemStack` on eject, single-slot reclaim (`onRemovedFromBoard`), and whole-block break (`WireGateBlock#onRemove` → `WireGateBlockEntity#dropExtraSlotContents`), while `stripTransientSavedChipKeys` strips the cartridge from `SavedChipData`, Pick-Block, and Clipboard so cloning never duplicates physical Punchcards.
- **Zero-Remesh Sweeping Playhead Faceplate:** Used a static recessed brass base sprite (`cam_sequencer_bg.png`) for `SlotVisual` so `ChipGridBakedModel` never schedules chunk remeshes as steps advance; live colored track span pips and the sweeping playhead bar draw client-side in `MiniReadoutRenderer` (matching `MicroScopeSlotModule` and `PITFALLS.md` chunk-remesh hygiene).
- **Quick Physical Card Interactions:** Plain right-click with a `BrassPunchcardItem` slots/swaps the cartridge and auto-imports stamped sequences; `Shift + Right-click` with a blank Punchcard stamps the current timeline straight onto the held card without opening a menu.

### Slice C — `Cam-Drum Sequencer` Horizontal Timeline Editor (`CamSequencerScreen`)
- **Strict `368×224` Modal Footprint (`PITFALLS.md` 720p Scale 3 Safety):** Sized `CamSequencerScreen` to `368×224 px` (within `427×240` at 1280×720 GUI Scale 3) so all 8 tracks (`13px` rows in `[Adv]`, `26px` rows in `[Simple]`), the 32-step beat-grouped ruler, transport buttons, value/track-name editors, and Punchcard cartridge buttons never clip vertically or horizontally.
- **Simple vs. Adv Painting Ergonomics:** In `[Simple]`, single-clicking an existing cell toggles it off cleanly for fast gate sequencing; in `[Adv]`, single-clicking an existing span selects it into the `Value` box for editing keyframe values (angles/RPMs/frequencies) without accidentally erasing it, while Right-click/drag always erases in both modes.
- **Batched Client Visual Smoke Test:** Per `AGENTS.md` (*Batch heavy client launches across 2–3 related UI slices*), deferring headless `xvfb-run` screenshot verification until Slice D + Priority 3 UI touches land so we boot `runClient` once for a combined batch.

### Slice D — `Cam-Drum Sequencer` `[Adv]` Timeline Superset
- **`Out_1..8` Upgraded to `PortType.ANY` (Strict Superset):** `PortType.ANY` connects cleanly to `Number`, `String`, `Vec3`, `ItemFilter`, `Target`, and `ANY` receivers without breaking any existing numeric wires while enabling typed `STRING`, `VEC3`, `PULSE`, and `@In1..@In4` pass-through tracks on the same 8 output pins.
- **Additive `CAM1` / `CAM2` Codec & Schema v2:** Purely numeric/non-sustain sequences still encode as compact `CAM1|` cards; timelines using typed tracks, `SMOOTH` ease, Sustain-Loop bounds, or `@In1..@In4` pass-through automatically upgrade to `CAM2|`. Both `CAM1|` and `CAM2|` decode seamlessly on both physical Punchcards and single-wire `[Adv] ProgramIn (String)` (cached per-string in `RuntimeState` so zero re-parsing occurs when static).
- **Intro / Sustain-Loop / Outro Semantics:** While `Play` stays high, playback advances `0 → sustainStart`, loops cleanly inside `[sustainStart..sustainEnd]`, and when `Play` drops low plays smoothly through `(sustainEnd + 1)..(stepCount - 1)`, firing a 1-tick `Finished` pulse and sleeping at `0` idle TPS. Shift-clicking the `Sus:` button in `CamSequencerScreen` snaps Sustain bounds directly to the selected span.

### Priority 3 Micro-Gate & Quaternion Pack (`RoutingAndMixerGates`)
- **Modular Extraction (`AGENTS.md` Pillar 6):** Placed the 11 new gates in a clean `core/gate/RoutingAndMixerGates.java` class invoked from `GateRegistry` instead of growing `GateRegistry.java` past 2,100 lines.
- **ReDoS Protection on `signal_check`:** Bounded `re:<regex>` expressions to `≤ 64` chars and explicitly rejected nested quantifiers (e.g. `(a+)+`, `(.*)*`) and backreferences so untrusted multiplayer regexes can never stall the server thread.
- **`quat_compose` Tier & Existing Quaternion Gate Compatibility:** Kept `quat_angle_delta`/`quat_slerp`/`world_to_local`/`local_to_world`/`vec_rotate_angles` at Tier 2 (matching existing `ChipCatalogAndMagazineTest` assertions), put `control_mixer` at Tier 2, and kept `quat_compose` at Tier 1 per the Priority 3 roadmap bullet—adding optional `[Adv]` 1-wire `Angles (Vec3: Pitch, Yaw, Roll)` inputs across all 6 quaternion/frame gates with 100% backwards-compatible scalar fallback.
- **`control_mixer` Presets Without Extra Screen Bloat:** Implemented 4 built-in presets (`0=Tank Drive`, `1=Quadcopter X`, `2=Twin-Prop Airship`, `3=V-Tail`) with peak normalization + `Gain` scaling directly on a standard `WireGateBlock` chip (a visual 4×8 custom-weight matrix screen can be layered on later if desired).

### Priority 3 — Vanilla `Observer`, `Detector Rail` & Create `Smart Observer` / `Threshold Switch` Adapters
- **Chunk-Safe `ObserverBlock` Stage Inspection:** Verified `ObserverBlock.FACING` points toward the observed block via `javap -c` on `neoforge-21.1.248-merged.jar`, gated the neighbor lookup behind `level.isLoaded(targetPos)` so observers on chunk borders never force-load adjacent chunks, and prioritized standard Vanilla integer stage properties (`age` > `honey_level` > `level` > `charges` > `moisture` > `bites`) in pure-Java `ForeignAdapterMath`.
- **Create 6.0 `SmartObserverBlockEntity` & `ThresholdSwitchBlockEntity`:** Verified exact Create `6.0.10-280` APIs (`AllBlockEntityTypes.SMART_OBSERVER`, `AllBlockEntityTypes.THRESHOLD_SWITCH`, `SmartObserverBlock.POWERED`, `be.turnOffTicks`, `FilteringBehaviour.TYPE`, `be.isPowered()`, `be.getStockLevel()`, `be.getMinLevel()`, `be.getMaxLevel()`, `be.getLevelForDisplay()`). `SmartObserver` polls at `POLL_FAST_TICKS = 2` so brief funnel/belt pulses are never dropped, while `ThresholdSwitch` safely falls back to `displayLevel` whenever `maxLevel <= minLevel`.

### Priority 3 — Toolgun Wiring QoL & Signal Debugging Pack
- **Sticky Source Multi-Drop Fan-Out Ergonomics:** Added backwards-compatible `sourceFirst` to `PendingWireSelection` and `stickySourceFanOut` (`false` by default) to `WiringToolSettings` (`StatePart`, staying safely under DFU's 16-field `RecordCodecBuilder` cap). Source-only blocks (Levers, Buttons, Sensors, Constants) and idle Output clicks in `SplitPortPickerScreen` start a sticky source immediately, and enabling `Fan-Out: Sticky` in Toolgun Settings also promotes the linked source after a normal Receiver → Source click so wiring 1 source to 8 receivers takes 8 clicks (Right-click in air or `Shift + Left-click` drops it).
- **Inline `[Auto-Match]` Checklist Inside `SplitPortPickerScreen`:** Rather than adding another modal screen class, clicking `[Auto-Match (N)]` toggles a compact checkbox list right inside `SplitPortPickerScreen` (strictly `≤ 228px` tall for 720p GUI Scale 3), letting players uncheck any unwanted pairs before batch-linking normal individual wires via `ToolPortSelectPayload.Action.AUTO_MATCH_LINK`.
- **Opt-In 1-Click Wire Splice (`Splice: OFF` by Default):** Kept `allowWireSplice = false` by default per user request to prevent accidental splices. When opted in, right-clicking an existing hanging wire in `Wire` mode while idle flashes the Toolgun's selected compatible 1-in/1-out chip into an open slot on the receiver's (or source's) 3×3 board and atomically rewires `Src → Chip → Dst` (rolling back cleanly and refunding the Blank Chip if incompatible).
- **Zero-Idle-Cost `PulseCatcher`:** Samples active Live Inspect & Trace targets every tick (`O(active debug viewers)`, zero cost when nobody is inspecting/tracing) while keeping network updates throttled at 5 Hz, stretching 1-tick pulses for `10` ticks (`0.5s`) with a crisp `⚡` pip so brief triggers never slip between 5 Hz refreshes.

### Priority 3 — `Pod Controller` Cockpit Input Expansion
- **Zero-Global-Keybind, Zero-Mixin Key Capture & Suppression:** Used physical GLFW polling (`InputConstants.isKeyDown` / `glfwGetMouseButton`) + NeoForge `InputEvent.MouseScrollingEvent` and `InputEvent.Key` with zero registered global `KeyMapping`s (honoring `AGENTS.md` Pillar 3). Because NeoForge `InputEvent.Key` is non-cancelable (verified via `javap`), `ClientPodInputHandler.onClientTickPre()` cleanly drains non-core `KeyMapping`s when `SeatedKeybindMode` resolves to override (`AUTO` when ≥1 `AuxKey` port is wired, or explicit `OVERRIDE`), keeping core movement/camera/screenshot/chat keys intact and letting `[ESC]` immediately release cockpit key capture with a persistent `"Cockpit Keys Active — Press [ESC] to release"` bottom-bar HUD notice.
- **4 Safe Configurable `[Adv]` AuxKeys (`R`, `F`, `G`, `V` Defaults):** Sanitized all AuxKey assignments to reject `ESC`, `Space`, `W/A/S/D`, and `Shift` so pilots can never lock themselves out of flight or dismount, and only cancel hotbar mouse-scroll when a `Scroll` output wire is actually connected (and the pilot isn't holding a Brass Toolgun).
