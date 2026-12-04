package com.magsin.vpn.data.repo

/** Quota warning: [level] is 80 or 95 (percent). */
data class UsageAlert(
    val level: Int,
    val fraction: Float,
    val remainingBytes: Long?,
)

/**
 * Burn-down estimate: how much the account spends per day and how long the
 * remaining quota lasts at that rate. Null [daysLeft] means "not enough days of
 * history yet" (or unlimited quota).
 */
data class UsageForecast(
    val dailyBytes: Long,
    val daysLeft: Int?,
    val remainingBytes: Long?,
)
