package com.example.emotiguard

import org.json.JSONArray
import org.json.JSONObject

/** Signals the app computes every frame. Blendshape-based ones are 0..1 (after calibration). */
enum class Feature(val label: String, val unit: String = "", val displayMax: Float = 1f) {
    MOUTH_OPEN("Mouth open"),
    SMILE("Smile"),
    FROWN("Lip corners down"),
    LIP_PUCKER("Lip pucker"),
    LIP_PRESS("Lips pressed"),
    BROW_RAISE("Eyebrows raised"),
    BROW_FURROW("Brow furrow"),
    EYES_WIDE("Eyes wide open"),
    EYES_CLOSED("Eyes closed"),
    HEAD_TURN("Head turn (yaw)", "°", 45f),
    HEAD_NOD("Head up/down (pitch)", "°", 45f),
    HEAD_TILT("Head tilt (roll)", "°", 45f),
    HEAD_MOVEMENT("Head movement speed", "°/s", 200f),
    DISTRESS("Distress score"),
    NO_FACE("No face visible", "s", 10f)
}

enum class Op(val symbol: String) {
    GT(">"), LT("<");
    fun test(v: Float, t: Float) = if (this == GT) v > t else v < t
}

enum class Action { ALARM, SMS, NTFY, TELEGRAM }

data class Rule(
    val id: String,
    val name: String,
    val feature: Feature,
    val op: Op,
    val threshold: Float,
    val holdMs: Long,        // condition must stay true this long
    val cooldownMs: Long,    // minimum gap between two firings
    val actions: Set<Action>,
    val enabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name)
        .put("feature", feature.name).put("op", op.name)
        .put("threshold", threshold.toDouble())
        .put("holdMs", holdMs).put("cooldownMs", cooldownMs)
        .put("actions", JSONArray(actions.map { it.name }))
        .put("enabled", enabled)

    companion object {
        fun fromJson(o: JSONObject): Rule {
            val acts = o.optJSONArray("actions") ?: JSONArray()
            return Rule(
                id = o.optString("id", o.getString("name")),
                name = o.getString("name"),
                feature = Feature.valueOf(o.getString("feature")),
                op = Op.valueOf(o.optString("op", "GT")),
                threshold = o.getDouble("threshold").toFloat(),
                holdMs = o.optLong("holdMs", 1000),
                cooldownMs = o.optLong("cooldownMs", 30000),
                actions = (0 until acts.length()).map { Action.valueOf(acts.getString(it)) }.toSet(),
                enabled = o.optBoolean("enabled", true)
            )
        }

        fun listToJson(rules: List<Rule>): String =
            JSONArray(rules.map { it.toJson() }).toString(2)

        /** Throws on malformed input so the settings screen can show the error. */
        fun listFromJson(json: String): List<Rule> {
            val arr = JSONArray(json)
            return (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }

        val DEFAULTS = listOf(
            Rule("distress", "Sustained distress", Feature.DISTRESS, Op.GT, 0.35f, 2000, 60000,
                setOf(Action.ALARM, Action.NTFY)),
            Rule("drowsy", "Eyes closed > 2s (drowsy)", Feature.EYES_CLOSED, Op.GT, 0.6f, 2000, 15000,
                setOf(Action.ALARM)),
            Rule("mouth", "Mouth wide open (yawn/scream)", Feature.MOUTH_OPEN, Op.GT, 0.6f, 1500, 30000,
                setOf(Action.ALARM, Action.NTFY)),
            Rule("brows", "Eyebrows raised", Feature.BROW_RAISE, Op.GT, 0.5f, 1000, 30000,
                setOf(Action.NTFY)),
            Rule("shock", "Eyes wide open (shock)", Feature.EYES_WIDE, Op.GT, 0.5f, 1000, 30000,
                setOf(Action.NTFY), enabled = false),
            Rule("movement", "Rapid head movement", Feature.HEAD_MOVEMENT, Op.GT, 120f, 800, 30000,
                setOf(Action.NTFY)),
            Rule("lookaway", "Looking away", Feature.HEAD_TURN, Op.GT, 30f, 3000, 30000,
                setOf(Action.ALARM), enabled = false),
            Rule("absent", "Face not visible for 10s", Feature.NO_FACE, Op.GT, 10f, 0, 60000,
                setOf(Action.ALARM, Action.NTFY, Action.SMS))
        )
    }
}

/** Tracks how long each rule's condition has held and enforces cooldowns. */
class RuleEngine {
    private val activeSince = HashMap<String, Long>()
    private val lastFired = HashMap<String, Long>()

    @Synchronized
    fun evaluate(rules: List<Rule>, f: Map<Feature, Float>, now: Long): List<Pair<Rule, Float>> {
        val fired = mutableListOf<Pair<Rule, Float>>()
        val faceVisible = (f[Feature.NO_FACE] ?: 0f) == 0f
        for (r in rules) {
            if (!r.enabled) continue
            // Facial-expression rules are meaningless without a face (all values read 0)
            if (r.feature != Feature.NO_FACE && !faceVisible) { activeSince.remove(r.id); continue }
            val v = f[r.feature] ?: continue
            if (r.op.test(v, r.threshold)) {
                val start = activeSince.getOrPut(r.id) { now }
                val last = lastFired[r.id]
                if (now - start >= r.holdMs && (last == null || now - last >= r.cooldownMs)) {
                    lastFired[r.id] = now
                    fired += r to v
                }
            } else {
                activeSince.remove(r.id)
            }
        }
        return fired
    }

    @Synchronized
    fun reset() { activeSince.clear(); lastFired.clear() }
}
