package com.magsin.vpn.domain.model

/** UI-facing connection state of the tunnel. */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState

    /** [sinceMillis] is when the tunnel came up; drives the duration timer. */
    data class Connected(val sinceMillis: Long) : ConnectionState

    data object Disconnecting : ConnectionState
}

/** Why a connection attempt was refused. */
enum class BlockReason {
    ACCOUNT_DISABLED,
    SUBSCRIPTION_EXPIRED,
    SUBSCRIPTION_EXHAUSTED,
    NO_SERVERS,
    VPN_PERMISSION_DENIED,
    UNKNOWN,
}
