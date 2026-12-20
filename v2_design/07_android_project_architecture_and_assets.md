# Android Project Architecture & Asset Pipeline Plan

> **Goal:** A clean, scalable, 100% offline-first **Kotlin + Jetpack Compose** Android architecture capable of hosting all **46 brain games** with <15 MB APK size, locked 60/90/120 FPS Canvas rendering, unit-testable neuroscience math, and **zero copyright-risky web-scraped assets**.

---

## 1. Asset, Icon & Audio Sourcing Strategy (No Random Web Scraping!)

Scraping random icons or images from web search causes mismatched line weights, blurry scaling on high-DPI OLED screens, APK bloat, and licensing risk. Instead, use a **4-tier clean asset pipeline** tailored to Dark Neuro-Minimalist design:

| Asset Category | Where It's Used | Sourcing Method | Why It's Best |
| :--- | :--- | :--- | :--- |
| **1. UI & Everyday Object Icons** | Bottom nav, category tabs, *Market Run* items, *Fragment Link* symbols, *Errand Master* map pins, *Scene Recall* / *Perception Gap* objects | **Open-Source Vector Icon Sets** (**Lucide** / **Phosphor** / **Material Symbols** — MIT / Apache 2.0) imported as crisp **Android Vector Drawables (`.xml`)** or Compose `ImageVector`s | Uniform `1.5dp` stroke weight, 1–2 KB each, razor-sharp at any DPI, tintable dynamically to network accents (`Cyan`, `Violet`, `Amber`, `Magenta`, `Emerald`), 100% commercial-safe. |
| **2. In-Game Stimuli & 2.5D/3D Visuals** | Shapes, orbs, waveforms (*Glitch Sense*), optical illusions (*Reality Drift*), grids, rotated rooms (*Room Recall 3D*), voxels (*Pack It 3D*), wireframes (*Rotate & Solve 3D*), vector blueprints (*Spot the Difference*) | **100% Procedural Compose `Canvas` (`DrawScope`)** | Infinite non-repeating puzzles, locked 120 FPS animation, crisp OLED glow gradients, zero bitmap memory overhead. |
| **3. Brand & Store Artwork** | Adaptive App Icon, Play Store Feature Graphic, Onboarding / Empty-State hero illustrations | **AI-Generated Custom Artwork** (via built-in `image-generator`) + Vector XML adaptive launcher icon | Cohesive bespoke obsidian-and-light branding, 100% copyright-clean, zero stock-art look. |
| **4. Audio & Voice Cues** | UI ticks, pentatonic chimes, glitch brakes (*Inhibit Gate* / *Tempo Bind*), spoken digits/letters (*Number Echo* / *Echo Grid* / *Crossfire*), layered sounds (*Sound Detective*) | **Synthesized PCM WAVs** (generated via a build-time Python script) + **Pre-baked short voice `.ogg` clips** (`0–9`, `A–Z`, `Left/Right/Colors`) + CC0 environmental loops for *Sound Detective* | Preloading tiny clips in Android `SoundPool` / Oboe eliminates live TTS latency spikes (150–400 ms) and guarantees zero copyright issues. |

> **Target APK Size:** Even with all 46 games, 150+ crisp vector icons, and preloaded sound clips, the release `.aab` / `.apk` stays comfortably **under 12–15 MB**.

---

## 2. Multi-Module Gradle Project Architecture

A modular structure keeps incremental builds fast, makes all neuroscience math 100% JVM unit-testable (without needing an emulator), and lets all 46 games plug into the multi-game library automatically via Hilt `@IntoSet` multibinding:

```text
BrainGamesAndroid/
├── build-logic/                        # Shared Gradle convention plugins (Compose, Hilt, Kotlin)
├── tools/
│   └── audio_gen/                      # Python script to synthesize clean pentatonic WAVs & cues
├── app/                                # App entry point, MainActivity, NavHost, Hilt root
│   └── ui/
│       ├── onboarding/                 # 10-sec Device Tap Latency Calibration + intro
│       ├── library/                    # 5-Category Multi-Game Library Home + Daily Mix strip
│       ├── telemetry/                  # 5 Real Cognitive Biomarkers dashboard (IIV, SSRT, etc.)
│       └── progress/                   # History, streaks, Memory Thread vault & Strategy Journal
├── core/
│   ├── designsystem/                   # Dark Neuro-Minimalist theme, OLED colors, Canvas glow utils, Vector Icon Registry
│   ├── neuro/                          # Pure Kotlin JVM module (zero Android deps, 100% unit-tested)
│   │   ├── AdaptiveStaircase.kt        # 2-up/1-down & 3-up/1-down psychophysical scaling (~80% target)
│   │   ├── TelemetryCalculator.kt      # IIV Focus Stability, Switch Cost, SSRT, d', Bias Entropy
│   │   ├── MarkovBiasPredictor.kt      # Multi-order Markov + timing predictor for Bias Mirror
│   │   ├── MemoryThreadEngine.kt       # Cross-Game Delayed Recall cue generator & scheduler
│   │   └── StrategyCardCatalog.kt      # Error-pattern -> 1-line real-world transfer insight mapper
│   ├── sensory/                        # Android hardware-precision layer
│   │   ├── FrameClock.kt               # withFrameNanos / Choreographer exact ms frame stepper
│   │   ├── HapticConductor.kt          # VibrationEffect primitives (hit, brake, error, rhythm)
│   │   ├── LowLatencyAudioEngine.kt    # SoundPool / Oboe preloaded tone + voice playback
│   │   └── LatencyCalibrator.kt        # Per-device touch+display baseline offset store
│   └── data/                           # Room DB + DataStore (100% offline-first)
│       ├── entities/                   # SessionEntity, TrialMetricEntity, GameTierEntity, MemoryThreadEntity
│       └── repository/                 # TelemetryRepository, ProgressRepository
├── engine/
│   └── gamehost/                       # Shared GameHostScreen + 8 Reusable Compose Canvas Engines
│       ├── BrainGamePlugin.kt          # Universal plugin contract implemented by all 46 games
│       ├── GameHostScreen.kt           # Unified HUD, countdown, 5s neural reset, pause, post-game summary
│       ├── engines/
│       │   ├── TachistoscopeFlashEngine.kt     # 4 Speed flash games
│       │   ├── StreamTrialEngine.kt            # 10 rapid conflict/switching/override games
│       │   ├── PhysicsMotionCanvasEngine.kt    # 5 orbital/tracking/rhythm games
│       │   ├── GridSequenceMemoryEngine.kt     # 6 span/N-back/grid memory games
│       │   ├── VisualInspectionEngine.kt       # 7 procedural matrix/scene/receipt games
│       │   ├── Isometric3DCanvasEngine.kt      # 3 rotated 2.5D/3D wireframe & voxel games
│       │   ├── GraphAndPlanningEngine.kt       # 3 route/errand/market constraint games
│       │   └── DeductionAndDecisionEngine.kt   # 8 Bayesian/Markov/logic/EV/audio games
└── games/                              # 5 feature modules (46 thin, clean game plugins)
    ├── speed/                          # 5 plugins (FlashTap, RapidCompare, PeripheralPulse, VelocityGrid, BlinkCatch)
    ├── focus/                          # 12 plugins
    ├── memory/                         # 10 plugins
    ├── flexibility/                    # 9 plugins
    └── logic/                          # 10 plugins
```

---

## 3. How Every Game Plugs In (`BrainGamePlugin` Contract)

Every single one of the 46 games implements one lightweight interface and registers itself automatically into the library via Hilt `@Binds @IntoSet`:

```kotlin
interface BrainGamePlugin {
    val id: GameId
    val title: String
    val category: CognitiveCategory        // SPEED, FOCUS, MEMORY, FLEXIBILITY, LOGIC
    val accentColor: Color
    val supportedModes: List<GameMode>     // e.g., STANDARD, UPGRADED_TWIST, OVERDRIVE
    val supportsMemoryThread: Boolean      // True for Market Run, Number Echo, etc.

    /** Small animated Compose Canvas glyph rendered on the Library card */
    @Composable
    fun CardPreviewGlyph(modifier: Modifier)

    /** Creates the game's isolated state machine wired to the shared neuro staircase */
    fun createController(
        mode: GameMode,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,            // HapticConductor + LowLatencyAudioEngine
    ): GameController

    /** Renders the live playable Canvas / UI inside the unified GameHostScreen */
    @Composable
    fun GameViewport(
        controller: GameController,
        modifier: Modifier,
    )
}
```

### Why This Architecture Scales Effortlessly to 46 Games:
1. **Zero Boilerplate:** Adding Game #11 or Game #46 doesn't touch navigation, timers, scoring, database schemas, haptics, or summary screens—`GameHostScreen` handles all of it uniformly.
2. **Consistent Telemetry Automatically:** Every `GameController` emits standardized `TrialEvent(isCorrect, reactionTimeMs, isSwitchTrial, isStopTrial, isLureTrial, difficultyLevel)` objects. `TelemetryCalculator` automatically updates the user's **5 Cognitive Biomarkers** without custom dashboard code per game.
3. **Clean Separation of Math & UI:** All procedural puzzle generators (Bayesian clue trees, WCST rule mutators, Markov bias AI, 2.5D isometric projection math, System-1 trap generators) live in pure Kotlin classes—instantly testable via fast JUnit tests.

---

## 4. Key Libraries & Versions (Modern Android Stack)

* **Language & Concurrency:** Kotlin 2.1+, Coroutines & `StateFlow`
* **UI:** Jetpack Compose BOM (Material 3, Compose `Canvas`, Compose Navigation)
* **Dependency Injection:** Hilt (`@IntoSet` multibinding for all 46 `BrainGamePlugin`s)
* **Local Storage:** Room (SQLite with KSP) + Jetpack DataStore (Preferences)
* **Audio:** Android `SoundPool` (Wave 1) with optional C++ **Google Oboe** wrapper for ultra-low-latency rhythm in *Tempo Bind* (Wave 2)
* **Testing:** JUnit 5 + Turbine (Flow testing for `:core:neuro`) + Compose UI Test

---

## 5. Step-by-Step Creation Plan (Starting Wave 1)

1. **Step 1 — Scaffold Gradle Project & Theme:** Create the multi-module Android project with `:core:designsystem` (Dark Neuro-Minimalist theme + Lucide/Material Vector Icon Registry) and `:core:neuro` (`AdaptiveStaircase`, `TelemetryCalculator`, `MarkovBiasPredictor`).
2. **Step 2 — Generate Initial Assets:**
   * Generate bespoke Dark Neuro-Minimalist adaptive app icon & brand visuals using `image-generator`.
   * Run a small Python synthesizer script (`tools/audio_gen/`) to produce crisp royalty-free pentatonic chimes, clicks, and glitch brake WAVs into `res/raw/`.
3. **Step 3 — Build Core Shell & `GameHostScreen`:** Implement the 5-category multi-game library screen, 10-second `LatencyCalibrator`, `HapticConductor`, Room DB, and unified `GameHostScreen`.
4. **Step 4 — Implement First 4 Reusable Engines + Wave 1 (10 Flagship Games — 2 per Category):**
   * *Speed:* **Peripheral Pulse** (UFOV) + **Velocity Grid** (TMT-A/B)
   * *Focus:* **Dual Attention** (MOT + Eclipse) + **Inhibit Gate** (SST + SART)
   * *Memory:* **Echo Grid** (Dual *N*-Back) + **Number Echo** (Backward/Sorted)
   * *Flexibility:* **Shape Sort** (Silent WCST) + **Context Switch** (Switch Cost)
   * *Logic:* **Bias Mirror** (Markov AI + Bias Report) + **Prior Shift** (Bayesian Odds)
5. **Step 5 — Waves 2–4:** Complete the remaining 4 shared Canvas engines and plug in the remaining 36 games (12 per wave) + **Cross-Game Memory Threads** and the **5-Biomarker Telemetry Dashboard**.
