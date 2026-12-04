package com.magsin.vpn.vpn

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Keeps the last few hundred tunnel events in memory so a user can send a
 * report instead of a screenshot, and so a failure is explainable after the
 * fact (the system log is not readable without adb).
 *
 * Nothing secret may enter this buffer: callers pass stage names and public
 * facts (host, port, protocol, error text), never UUIDs, passwords or links,
 * and [report] still redacts anything that looks like a credential.
 */
object TunnelDiagnostics {

    private const val MAX_LINES = 200

    private val lines = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun log(stage: String, message: String) {
        val line = "${timeFormat.format(Date())} [$stage] ${redact(message)}"
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        android.util.Log.i("MagsinDiag", line)
    }

    @Synchronized
    fun clear() = lines.clear()

    @Synchronized
    fun snapshot(): List<String> = lines.toList()

    /**
     * Human-readable report for the share sheet: app/device header, the last
     * connection state and every buffered line.
     */
    fun report(
        appVersion: String,
        device: String,
        serverName: String?,
        protocol: String?,
        lastError: String?,
    ): String {
        val header = buildString {
            appendLine("Magsin diagnostics")
            appendLine("app: $appVersion ($device)")
            appendLine("server: ${serverName ?: "-"} (${protocol ?: "-"})")
            appendLine("last error: ${lastError ?: "-"}")
            appendLine("---")
        }
        val body = snapshot().joinToString("\n").ifBlank { "(no events)" }
        return redact(header + body)
    }

    /** Removes credentials and full links from any text that reaches the UI. */
    fun redact(text: String): String {
        var out = text
        out = out.replace(UUID_LIKE, "<id>")
        out = out.replace(LINK_LIKE, "<link>")
        out = out.replace(BEARER_LIKE, "<token>")
        return out
    }

    private val UUID_LIKE = Regex(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
    )

    /** Any scheme://... share link: it carries the account's credentials. */
    private val LINK_LIKE = Regex("(?:vless|vmess|trojan|ss|ssr)://\\S+", RegexOption.IGNORE_CASE)

    private val BEARER_LIKE = Regex("[A-Za-z0-9_-]{40,}")
}
