package com.magsin.vpn.domain.model

/** The signed-in user's referral state, as returned by /api/magsin/invite. */
data class InviteInfo(
    val code: String,
    val link: String?,
    val bonusGb: Int,
    val invites: Int,
    val earnedGb: Int,
    val redeemed: Boolean,
)
