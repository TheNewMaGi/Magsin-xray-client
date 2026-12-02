package com.magsin.vpn.domain.model

/** Everything the Home and Account screens need about the subscription. */
data class Subscription(
    val username: String,
    val planNote: String?,
    val status: String,
    val usedBytes: Long,
    val limitBytes: Long?,
    val expireAtMillis: Long?,
    val daysLeft: Int?,
    val canConnect: Boolean,
    val blockReason: String?,
) {
    /** 0f..1f, or null when the plan is unlimited. */
    val usageFraction: Float?
        get() {
            val limit = limitBytes ?: return null
            if (limit <= 0L) return null
            return (usedBytes.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
        }

    val isExpired: Boolean get() = blockReason == "expired"
    val isExhausted: Boolean get() = blockReason == "limited"
}
