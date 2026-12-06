package com.magsin.vpn.domain.model

/**
 * What redeeming a code actually did. An expired or data-exhausted account
 * gets its plan revived alongside the extra GB, so the app must not promise
 * "GB added" when the user still cannot connect.
 */
data class InviteReward(
    val bonusGb: Int,
    /** The plan was expired or data-exhausted and is usable again. */
    val reactivated: Boolean,
    /** An unlimited plan gains no quota; the GB only reached the inviter. */
    val unlimited: Boolean,
)

/** The signed-in user's referral state, as returned by /api/magsin/invite. */
data class InviteInfo(
    val code: String,
    val link: String?,
    val bonusGb: Int,
    val invites: Int,
    val earnedGb: Int,
    val redeemed: Boolean,
)
