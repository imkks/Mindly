package com.evertrail.mindy.core.neuro

object StrategyCardCatalog {
    fun cardFor(gameId: GameId, accuracy: Float): String = when (gameId) {
        // Core 5 Starter Games
        GameId.SIGNAL_SWEEP ->
            "Anchor your gaze near the center of the grid and let distinctive target features pop out peripherally before tapping."

        GameId.MEMORY_MATRIX ->
            "Group illuminated tiles into one visual shape or letter outline rather than memorizing separate grid coordinates."

        GameId.FOCUS_GRID ->
            "Keep a soft central fixation and search the corners peripherally — jumping your eyes randomly slows down every sweep."

        GameId.SEQUENCE_BUILDER ->
            "Solve one rule dimension at a time: check numeric growth ratios first, then verify rotation direction independently."

        GameId.RULE_SWITCH ->
            if (accuracy < 0.78f)
                "Say the active rule word ('SHAPE', 'COLOR', or 'COUNT') silently before touching a sorting bin after each flip."
            else
                "Notice the exact instant a rule banner switches — taking 150ms to reset beats reacting with yesterday's habit."

        // Wave 1
        GameId.PERIPHERAL_PULSE ->
            if (accuracy < 0.72f)
                "Relax your gaze on the center glyph instead of darting your eyes — wide soft focus spots edge motion faster."
            else
                "Practice keeping a wide peripheral scan while driving or walking through crowded crossings today."

        GameId.VELOCITY_GRID ->
            "When alternating numbers and letters, whisper the *next* category type ahead before locating the node."

        GameId.DUAL_ATTENTION ->
            "Group moving targets into an imaginary triangle — tracking one shape centroid beats chasing separate dots."

        GameId.INHIBIT_GATE ->
            if (accuracy < 0.75f)
                "Notice when your tap speed creeps faster — micro-accelerations predict impulsive mistakes before they happen."
            else
                "Use a 1-second pause before hitting Send on urgent messages today to recruit your braking circuit."

        GameId.ECHO_GRID ->
            "Silently rehearse only the oldest N-back anchor right after each update; let the newest item sit in fresh memory."

        GameId.NUMBER_ECHO ->
            "Chunk sequences into pairs or triplets (e.g., 49-27) whenever memorizing verification codes or phone numbers."

        GameId.SHAPE_SORT ->
            "The instant negative feedback flashes, explicitly drop your previous rule hypothesis before testing the next one."

        GameId.CONTEXT_SWITCH ->
            "When switching tasks at work, take 3 seconds to name the *new* rule before touching the first item."

        GameId.BIAS_MIRROR ->
            "Humans avoid streaks and over-alternate; to break habits in strategy, commit to repeating or flipping deliberately."

        GameId.PRIOR_SHIFT ->
            "Before locking a judgment, ask: 'What single piece of evidence would flip my leading guess?'"

        // Wave 2
        GameId.FLASH_TAP ->
            "Snapshot the overall shape formed by flashing dots as one silhouette instead of counting separate coordinates."

        GameId.RAPID_COMPARE ->
            "Scan left-to-right anchors in identical order (corners first, then edges) to catch single-segment differences fast."

        GameId.COLOR_INTERFERENCE ->
            "Briefly blur or soften word focus so ink hue reaches your conscious decision before semantic reading kicks in."

        GameId.TEMPO_BIND ->
            "Anchor silent beats to a subtle internal subdivision (one-and-two-and) to curb drift when external cues vanish."

        GameId.GLITCH_SENSE ->
            "Sweep telemetry grids row-by-row like a scanner — trusting a calm clean-sweep prevents panicked false alarms."

        GameId.PATTERN_RECALL ->
            "Rehearse glowing tile paths as a named motion gesture (e.g., 'L-turn up, diagonal down') during the delay."

        GameId.MARKET_RUN ->
            "Group errands or items into 2-word mental categories (e.g., 'desk + tech') before stepping into distractions."

        GameId.ROOM_RECALL_3D ->
            "Anchor items relative to a room landmark (wall/corner) rather than screen left/right so mental rotation stays intact."

        GameId.PHASE_SHIFT ->
            "Use the brief inter-trial beat to pre-load the upcoming rule before the next stimulus even appears."

        GameId.CROSS_WIRE ->
            "On reversed cues, mentally verbalize the required tap direction ('LEFT') before moving your thumb."

        GameId.BIG_BET ->
            "Pause after big flashy wins — short-term reward spikes often mask long-term negative expected value."

        GameId.PATH_ARCHITECT ->
            "Trace backwards from the exit node before committing your first step to cut wasted detours in half."

        // Wave 3
        GameId.BLINK_CATCH ->
            "Anchor on the outer corner asymmetry first — it survives brief flashes better than inner lines."

        GameId.TARGET_DRIFT ->
            "Track slightly ahead of the orb's velocity curve instead of reacting after it moves past your finger."

        GameId.NOISE_FILTER ->
            "Lock gaze strictly on the center character width and treat peripheral banners as meaningless background texture."

        GameId.LEAD_LINE ->
            "Use gentle mirrored micro-corrections rather than darting full attention from left rail to right rail."

        GameId.RECEIPT_DETECTIVE ->
            "Verify the largest line items and percentage discounts first — big numbers hide the costliest errors."

        GameId.ECHO_STACK ->
            "Pair every pad flash with its pitch contour (low-high-low) so audio and spatial memory reinforce each other."

        GameId.GHOST_PATH ->
            "Encode paths as relative turns ('right, down, right') so a 90° or 180° room rotation never breaks recall."

        GameId.PERCEPTION_GAP ->
            "Only tag items you can place visually in memory — strong semantic familiarity alone is often a schema lure."

        GameId.MULTI_MATCH ->
            "Pick two cards that match on one obvious trait, then mentally construct the exact third card required."

        GameId.SPLIT_SELF ->
            "Convert every ratio or failure frame into a common base (out of 100) before choosing."

        GameId.LOGIC_CHAINS ->
            "Test step-to-step differences (count, angle, delta) independently rather than guessing whole shapes at once."

        GameId.ERRAND_MASTER ->
            "Place hard deadlines and prerequisites on the timeline first, then slot flexible stops around them."

        // Wave 4
        GameId.REALITY_DRIFT ->
            "When evaluating charts or proportions, mentally strip away surrounding framing arrows and background context."

        GameId.SOUND_DETECTIVE ->
            "Lock onto pitch contour direction (up-down-up) rather than raw loudness to cut through background noise."

        GameId.SPOT_THE_DIFFERENCE ->
            "Scan systematically in 4 quadrants — rapid random glancing triggers change blindness."

        GameId.FRAGMENT_LINK ->
            "Assign each uncovered icon a short verbal location tag (e.g., 'diamond top-right') for faster object binding."

        GameId.SCENE_RECALL ->
            "Sweep a new room Left → Center → Right and mentally note 1 color + 1 count per zone."

        GameId.MENTAL_SPRINT ->
            "Exhale lightly on each rule-shift alert and name the upcoming rule once before tapping."

        GameId.RAPID_LEXICON ->
            "When the lexical rule flips, focus strictly on the word's first sound or category tag — ignore meaning if phonetic."

        GameId.ROTATE_SOLVE_3D ->
            "Trace the direction of the final 90° bend from the longest arm — mirror decoys bend the opposite way."

        GameId.SYMBOL_SHIFT ->
            "Isolate one property at a time (rotation, dot count, color) across the two examples before combining them."

        GameId.LOGIC_THREAD ->
            "Test one assumption ('Suppose A tells the truth') and follow implications forward to spot contradictions fast."

        GameId.CHANGE_RIGHT ->
            "Count *up* from the item price to the bill paid (coins first to reach whole dollars) instead of subtracting."

        GameId.PACK_IT_3D ->
            "Place your most awkward L- or T-shaped pieces into tight corners first; straight bars fill leftovers cleanly."
    }
}
