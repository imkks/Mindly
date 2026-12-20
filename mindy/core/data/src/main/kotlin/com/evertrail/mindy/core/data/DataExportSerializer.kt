package com.evertrail.mindy.core.data

import com.evertrail.mindy.core.neuro.BiomarkerSnapshot
import org.json.JSONArray
import org.json.JSONObject

object DataExportSerializer {
    fun toJson(
        displayName: String,
        sessions: List<SessionEntity>,
        tiers: List<GameTierEntity>,
        biomarkers: BiomarkerSnapshot,
        baselineLatencyMs: Long,
    ): String {
        val root = JSONObject()
        root.put("app", "Mindy Neuro-Minimalist")
        root.put("schemaVersion", 3)
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("profileName", displayName)
        root.put("baselineLatencyMs", baselineLatencyMs)

        val bioObj = JSONObject().apply {
            put("focusStabilityScore", biomarkers.focusStabilityScore ?: JSONObject.NULL)
            put("switchAgilityMs", biomarkers.switchAgilityMs ?: JSONObject.NULL)
            put("impulseBrakeMs", biomarkers.impulseBrakeMs ?: JSONObject.NULL)
            put("workingSpanLevel", biomarkers.workingSpanLevel?.toDouble() ?: JSONObject.NULL)
            put("biasResistanceScore", biomarkers.biasResistanceScore ?: JSONObject.NULL)
            put("totalSessionsAnalyzed", biomarkers.totalSessionsAnalyzed)
        }
        root.put("biomarkers", bioObj)

        val tierArr = JSONArray()
        tiers.forEach { t ->
            tierArr.put(
                JSONObject().apply {
                    put("gameId", t.gameId)
                    put("currentTier", t.currentTier)
                    put("skillLevel", t.skillLevel.toDouble())
                    put("peakSkillLevel", t.peakSkillLevel.toDouble())
                    put("sessionsPlayed", t.sessionsPlayed)
                    put("updatedAtMs", t.updatedAtMs)
                },
            )
        }
        root.put("adaptiveTiers", tierArr)

        val sessionArr = JSONArray()
        sessions.forEach { s ->
            sessionArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("gameId", s.gameId)
                    put("modeName", s.modeName)
                    put("accuracy", s.accuracy.toDouble())
                    put("medianRtMs", s.medianRtMs)
                    put("endTier", s.endTier)
                    put("trialsCount", s.trialsCount)
                    put("strategyCard", s.strategyCard)
                    put("playedAtMs", s.playedAtMs)
                },
            )
        }
        root.put("sessions", sessionArr)
        return root.toString(2)
    }
}
