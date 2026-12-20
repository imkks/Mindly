# Android Build Roadmap — Shipping All 46 Games Smartly in Jetpack Compose

> **Core Engineering Insight:** Building 46 games one-by-one from scratch leads to burnout and code duplication. Instead, build **1 shared Neuro-Host + 8 reusable Compose Canvas Engine Families** so each individual game is a clean, lightweight ~200–400 line Kotlin module!

---

## 1. Tech Stack (100% Native, Offline-First, Dark Neuro-Minimalist)

* **UI & Rendering:** Kotlin + **Jetpack Compose** + **Compose `Canvas`** (`withFrameNanos` frame-locked animation loop for 60/90/120 Hz consistency).
* **Architecture:** Modular MVI / Unidirectional State (`StateFlow`) with a single `GameHostScreen` handling countdown, adaptive tier badge, 5-second neural reset transitions, pause/resume, and post-game Strategy Cards.
* **Persistence:** **Room** database storing per-trial reaction-time distributions (needed for Focus Stability IIV, Switch Cost, and SSRT), per-game staircase states, and active **Cross-Game Memory Threads**.
* **Audio & Haptics:** Android `SoundPool` (or C++ Oboe for sub-20 ms rhythm timing in *Tempo Bind*) + custom `VibrationEffect` haptic grammar (`HapticConductor`).
* **Zero Heavy 3D Engines Needed:** *Room Recall 3D*, *Rotate & Solve 3D*, and *Pack It 3D* run silky smooth at 120 FPS using a shared ~150-line **2.5D Isometric / 3D Wireframe Projection** helper on Compose `Canvas`.

---

## 2. The 8 Reusable Engine Families (How 46 Games Stay Clean & Maintainable)

Instead of 46 bespoke architectures, group games onto 8 shared Kotlin/Compose engine templates:

| # | Shared Engine Template | Games Powered (Total = 46) |
| :-: | :--- | :--- |
| **1** | `TachistoscopeFlashEngine` *(Frame-locked ms exposure + mask)* | *Flash Tap*, *Rapid Compare*, *Peripheral Pulse*, *Blink Catch* **(4)** |
| **2** | `StreamTrialEngine` *(Rapid trial-by-trial rule/conflict/override)* | *Color Interference*, *Noise Filter*, *Inhibit Gate*, *Shape Sort*, *Context Switch*, *Phase Shift*, *Cross Wire*, *Split Self*, *Rapid Lexicon*, *Mental Sprint* **(10)** |
| **3** | `PhysicsMotionCanvasEngine` *(60–120 FPS orb/path/rhythm tracking)* | *Velocity Grid*, *Dual Attention*, *Target Drift*, *Lead Line*, *Tempo Bind* **(5)** |
| **4** | `GridSequenceMemoryEngine` *(Grid tiles, audio spans & N-back)* | *Number Echo*, *Pattern Recall*, *Echo Stack*, *Fragment Link*, *Ghost Path*, *Echo Grid* **(6)** |
| **5** | `VisualInspectionEngine` *(Procedural vector boards, matrices & receipts)* | *Glitch Sense*, *Reality Drift*, *Receipt Detective*, *Spot the Difference*, *Perception Gap*, *Scene Recall*, *Multi Match* **(7)** |
| **6** | `Isometric3DCanvasEngine` *(2.5D/3D wireframe & voxel rotation)* | *Room Recall 3D*, *Rotate & Solve 3D*, *Pack It 3D* **(3)** |
| **7** | `GraphAndPlanningEngine` *(Node routes, errands & constraint maps)* | *Path Architect*, *Errand Master*, *Market Run* **(3)** |
| **8** | `DeductionAndDecisionEngine` *(Bayesian, AI Markov, logic, EV & audio)* | *Sound Detective*, *Logic Chains*, *Symbol Shift*, *Logic Thread*, *Big Bet*, *Prior Shift*, *Bias Mirror*, *Change Right* **(8)** |

---

## 3. Phased Rollout Plan (4 Clean Shipping Waves)

Build the shared core shell first, then ship games in balanced waves across all 5 categories so you always have a polished, testable app:

### Wave 1 — Foundation + 10 Flagship Games (2 per Category) *(Playable v1 Beta)*
* **Core Shell:** Multi-game 5-category library UI, `GameHostScreen`, `AdaptiveStaircase`, `LatencyCalibrator`, `HapticConductor`, `SynthAudioEngine`, and Room Telemetry DB.
* **Games:**
  * *Speed:* **Peripheral Pulse** *(Clinical UFOV)*, **Velocity Grid** *(TMT-A/B)*
  * *Focus:* **Dual Attention** *(MOT + Eclipse)*, **Inhibit Gate** *(SST + SART)*
  * *Memory:* **Echo Grid** *(Dual N-Back)*, **Number Echo** *(Backward/Sorted)*
  * *Flexibility:* **Shape Sort** *(True WCST)*, **Context Switch** *(Switch Cost)*
  * *Logic:* **Bias Mirror** *(Markov AI + Bias Report)*, **Prior Shift** *(Bayesian Odds)*

### Wave 2 — Core Engine Expansion + Cross-Game Memory Threads (+12 Games → 22 Total)
* Add **Cross-Game Memory Thread** scheduler + **5-Biomarker Telemetry Dashboard**.
* **Games:** *Flash Tap*, *Rapid Compare*, *Color Interference*, *Tempo Bind*, *Glitch Sense*, *Pattern Recall*, *Market Run* *(Thread Mode)*, *Room Recall 3D* *(2.5D Isometric)*, *Phase Shift*, *Cross Wire*, *Big Bet* *(EV + IGT)*, *Path Architect*.

### Wave 3 — High-Variety Procedural & Ecological Pack (+12 Games → 34 Total)
* **Games:** *Blink Catch*, *Target Drift*, *Noise Filter*, *Lead Line*, *Receipt Detective*, *Echo Stack*, *Ghost Path*, *Perception Gap*, *Multi Match*, *Split Self* *(Procedural Traps)*, *Logic Chains*, *Errand Master*.

### Wave 4 — Full 46-Game Library Completion + Daily Circuit (+12 Games → 46 Total)
* **Games:** *Reality Drift*, *Sound Detective*, *Spot the Difference*, *Fragment Link*, *Scene Recall*, *Mental Sprint* *(Multi-Game Medley)*, *Rapid Lexicon*, *Rotate & Solve 3D*, *Symbol Shift*, *Logic Thread*, *Change Right*, *Pack It 3D*.

---

## 4. Complete 46-Game Audit Summary (Upgraded vs. Previous Procedure)

| Category | Total | `[UPGRADED]` (26 Games) | `[PREVIOUS PROCEDURE + POLISH]` (20 Games) |
| :--- | :---: | :--- | :--- |
| **Speed** | 5 | *Peripheral Pulse*, *Velocity Grid*, *Blink Catch* (3) | *Flash Tap*, *Rapid Compare* (2) |
| **Focus** | 12 | *Dual Attention*, *Inhibit Gate*, *Glitch Sense*, *Tempo Bind*, *Reality Drift*, *Spot the Difference* (6) | *Color Interference*, *Target Drift*, *Noise Filter*, *Lead Line*, *Sound Detective*, *Receipt Detective* (6) |
| **Memory** | 10 | *Number Echo*, *Fragment Link*, *Perception Gap*, *Ghost Path*, *Echo Grid*, *Market Run*, *Room Recall 3D* (7) | *Pattern Recall*, *Echo Stack*, *Scene Recall* (3) |
| **Flexibility** | 9 | *Shape Sort*, *Mental Sprint*, *Split Self*, *Rotate & Solve 3D* (4) | *Multi Match*, *Context Switch*, *Phase Shift*, *Cross Wire*, *Rapid Lexicon* (5) |
| **Logic** | 10 | *Symbol Shift*, *Big Bet*, *Prior Shift*, *Bias Mirror*, *Errand Master*, *Pack It 3D* (6) | *Logic Chains*, *Path Architect*, *Logic Thread*, *Change Right* (4) |
| **Grand Total** | **46** | **26 Targeted Neurological/Creative Upgrades** | **20 Polished Original Procedures** |
