package com.magsin.vpn.data.remote.dto

import com.google.gson.annotations.SerializedName

// --- Auth -------------------------------------------------------------------

data class AuthRequest(
    @SerializedName("identity") val identity: String,
    @SerializedName("password") val password: String,
)

data class AuthRecordDto(
    @SerializedName("id") val id: String = "",
    @SerializedName("username") val username: String = "",
    @SerializedName("is_active") val isActive: Boolean = true,
    @SerializedName("plan_note") val planNote: String? = null,
)

data class AuthResponse(
    @SerializedName("token") val token: String,
    @SerializedName("record") val record: AuthRecordDto,
)

// --- /api/magsin/me ---------------------------------------------------------

data class MeResponse(
    @SerializedName("username") val username: String,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("plan_note") val planNote: String?,
    @SerializedName("status") val status: String,
    @SerializedName("used_traffic") val usedTraffic: Long,
    @SerializedName("lifetime_used_traffic") val lifetimeUsedTraffic: Long?,
    @SerializedName("data_limit") val dataLimit: Long?,
    @SerializedName("expire_at") val expireAt: String?,
    @SerializedName("expire_timestamp") val expireTimestamp: Long?,
    @SerializedName("days_left") val daysLeft: Int?,
    @SerializedName("online_at") val onlineAt: String?,
    @SerializedName("group_names") val groupNames: List<String>?,
    @SerializedName("can_connect") val canConnect: Boolean,
    @SerializedName("block_reason") val blockReason: String?,
    @SerializedName("cached") val cached: Boolean = false,
    @SerializedName("support_url") val supportUrl: String?,
    @SerializedName("fetched_at") val fetchedAt: String?,
)

// --- /api/magsin/configs ----------------------------------------------------

data class ConfigDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("protocol") val protocol: String,
    @SerializedName("address") val address: String,
    // The panel emits the port as a string; kept as-is to avoid Gson coercion
    // surprises (e.g. an empty port for some protocols).
    @SerializedName("port") val port: String?,
    @SerializedName("transport") val transport: String,
    @SerializedName("security") val security: String,
    @SerializedName("country_code") val countryCode: String?,
    @SerializedName("raw_link") val rawLink: String,
)

data class ConfigsResponse(
    @SerializedName("count") val count: Int,
    @SerializedName("updated_at") val updatedAt: String?,
    @SerializedName("configs") val configs: List<ConfigDto> = emptyList(),
)

// --- /api/magsin/password ---------------------------------------------------

data class ChangePasswordRequest(
    @SerializedName("current_password") val currentPassword: String,
    @SerializedName("new_password") val newPassword: String,
)

data class OkResponse(
    @SerializedName("ok") val ok: Boolean = true,
)

// --- /api/magsin/app-version ------------------------------------------------

data class AppVersionResponse(
    @SerializedName("version_code") val versionCode: Int = 0,
    @SerializedName("version_name") val versionName: String = "",
    @SerializedName("url") val url: String = "",
    @SerializedName("notes") val notes: String? = null,
)

// --- /api/magsin/event ------------------------------------------------------

data class EventRequest(
    @SerializedName("type") val type: String,
    @SerializedName("app_version") val appVersion: String = "",
    @SerializedName("device") val device: String = "",
    @SerializedName("detail") val detail: String = "",
    /** Only support reports carry a free-text message for the panel. */
    @SerializedName("message") val message: String? = null,
)

// --- /api/magsin/invite -----------------------------------------------------

data class InviteResponse(
    @SerializedName("code") val code: String = "",
    @SerializedName("link") val link: String? = null,
    @SerializedName("bonus_gb") val bonusGb: Int = 0,
    @SerializedName("invites") val invites: Int = 0,
    @SerializedName("earned_gb") val earnedGb: Int = 0,
    @SerializedName("redeemed") val redeemed: Boolean = false,
)

data class RedeemInviteRequest(
    @SerializedName("code") val code: String,
)

data class RedeemInviteResponse(
    @SerializedName("ok") val ok: Boolean = true,
    @SerializedName("bonus_gb") val bonusGb: Int = 0,
    @SerializedName("invites") val invites: Int = 0,
    @SerializedName("invitee_unlimited") val inviteeUnlimited: Boolean = false,
    @SerializedName("invitee_reactivated") val inviteeReactivated: Boolean = false,
    @SerializedName("invitee_renew_days") val inviteeRenewDays: Int = 0,
    @SerializedName("invitee_still_blocked") val inviteeStillBlocked: Boolean = false,
)

// --- Errors -----------------------------------------------------------------

data class ApiErrorResponse(
    @SerializedName("error") val error: String? = null,
    @SerializedName("message") val message: String? = null,
    @SerializedName("status") val status: Int? = null,
)

/** PocketBase auth endpoint error shape. */
data class PocketBaseAuthError(
    @SerializedName("message") val message: String? = null,
    @SerializedName("status") val status: Int? = null,
)
