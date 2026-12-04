package com.example.emotiguard

/** Free-vs-Pro feature policy, applied to rules at runtime. */
object Entitlements {
    const val PRO_PRODUCT_ID = "pro_unlock"   // must match the managed product id in Play Console
    const val FREE_MAX_RULES = 2

    /** Actions a free user may use (local alarm only). Pro unlocks online alerts. */
    private val FREE_ACTIONS = setOf(Action.ALARM)

    /**
     * Returns the rule set actually enforced for this tier.
     * Pro: unchanged. Free: at most FREE_MAX_RULES enabled rules, and online
     * actions (ntfy/Telegram) stripped so only the local alarm remains.
     */
    fun enforce(rules: List<Rule>, isPro: Boolean): List<Rule> {
        if (isPro) return rules
        var enabled = 0
        return rules.map { r ->
            if (!r.enabled) return@map r
            val withinLimit = enabled < FREE_MAX_RULES
            if (withinLimit) enabled++
            r.copy(enabled = withinLimit, actions = r.actions.intersect(FREE_ACTIONS))
        }
    }
}
