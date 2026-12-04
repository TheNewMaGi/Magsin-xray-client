package com.magsin.vpn.vpn

/**
 * TLS fragmentation strength: splits the ClientHello so a filter that matches
 * on the SNI in a single packet cannot classify the connection.
 *
 * OFF is the default; the core keeps its normal handshake.
 */
enum class FragmentMode {
    OFF,
    LIGHT,
    MEDIUM,
    STRONG,
    ;

    companion object {
        fun fromName(value: String?): FragmentMode =
            entries.firstOrNull { it.name == value } ?: OFF
    }
}
