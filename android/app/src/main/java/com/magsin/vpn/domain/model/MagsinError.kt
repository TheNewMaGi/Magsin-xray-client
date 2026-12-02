package com.magsin.vpn.domain.model

/**
 * A failure with a user-presentable Persian message and a stable code that
 * mirrors the backend's `error` field.
 *
 * Extends [Exception] so it can travel through [kotlin.Result].
 */
class MagsinError(
    val code: String,
    override val message: String,
    val httpStatus: Int? = null,
) : Exception(message) {

    companion object {
        const val CODE_INVALID_CREDENTIALS = "invalid_credentials"
        const val CODE_ACCOUNT_DISABLED = "account_disabled"
        const val CODE_SUBSCRIPTION_INACTIVE = "subscription_inactive"
        const val CODE_SUBSCRIPTION_EXHAUSTED = "subscription_exhausted"
        const val CODE_SUBSCRIPTION_MISSING = "subscription_missing"
        const val CODE_NETWORK = "network_error"
        const val CODE_UNAUTHORIZED = "unauthorized"
        const val CODE_RATE_LIMITED = "rate_limited"
        const val CODE_UNKNOWN = "unknown"

        fun network() = MagsinError(
            CODE_NETWORK,
            "عدم اتصال به سرور. اینترنت خود را بررسی کنید.",
        )

        fun unauthorized() = MagsinError(
            CODE_UNAUTHORIZED,
            "نشست شما منقضی شده است. دوباره وارد شوید.",
            401,
        )

        fun unknown(detail: String? = null) = MagsinError(
            CODE_UNKNOWN,
            detail ?: "خطای نامشخص. لطفاً دوباره تلاش کنید.",
        )
    }
}
