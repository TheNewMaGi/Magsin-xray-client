package com.magsin.vpn.data.repo

import com.magsin.vpn.data.remote.ApiErrors
import com.magsin.vpn.data.remote.PocketBaseApi
import com.magsin.vpn.data.remote.dto.RedeemInviteRequest
import com.magsin.vpn.domain.model.InviteInfo
import com.magsin.vpn.domain.model.InviteReward
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Referral program: the user's own code and redeeming a friend's code.
 *
 * The server owns the rules (one reward per new account, never your own code,
 * bonus size) and applies the extra quota on PasarGuard; the app only shows
 * what it gets back.
 */
@Singleton
class ReferralRepository @Inject constructor(
    private val api: PocketBaseApi,
) {

    suspend fun summary(): Result<InviteInfo> = withContext(Dispatchers.IO) {
        if (BuildFlags.useFakeData) {
            return@withContext Result.success(
                InviteInfo(
                    code = "MAGSIN",
                    link = null,
                    bonusGb = 3,
                    invites = 2,
                    earnedGb = 6,
                    redeemed = false,
                ),
            )
        }

        try {
            val response = api.invite()
            Result.success(
                InviteInfo(
                    code = response.code,
                    link = response.link?.takeIf { it.isNotBlank() },
                    bonusGb = response.bonusGb,
                    invites = response.invites,
                    earnedGb = response.earnedGb,
                    redeemed = response.redeemed,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(ApiErrors.map(t))
        }
    }

    /** What the bonus did to this account, or the server's error. */
    suspend fun redeem(code: String): Result<InviteReward> = withContext(Dispatchers.IO) {
        if (BuildFlags.useFakeData) {
            return@withContext if (code.trim().length >= 4) {
                Result.success(
                    InviteReward(
                        bonusGb = 3,
                        reactivated = false,
                        renewDays = 0,
                        stillBlocked = false,
                        unlimited = false,
                    ),
                )
            } else {
                Result.failure(IllegalArgumentException("invite_code_required"))
            }
        }

        try {
            val response = api.redeemInvite(RedeemInviteRequest(code.trim()))
            Result.success(
                InviteReward(
                    bonusGb = response.bonusGb,
                    reactivated = response.inviteeReactivated,
                    renewDays = response.inviteeRenewDays,
                    stillBlocked = response.inviteeStillBlocked,
                    unlimited = response.inviteeUnlimited,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(ApiErrors.map(t))
        }
    }
}
