package com.magsin.vpn.data.repo

import com.magsin.vpn.data.remote.dto.ConfigDto

/**
 * Panels often inject extra "config" entries into a subscription whose remark
 * is account information ("user_1042 · 12.4 GB left") instead of a real server.
 * They are valid share links, so the parser keeps them, but connecting to one
 * makes no sense and the row just repeats what the Home header already shows.
 */
object ConfigFilter {

    /** "12.4 GB", "512MB", "۳ گیگ" ... */
    private val TRAFFIC_AMOUNT = Regex(
        """[0-9۰-۹٠-٩]+(?:[.,][0-9۰-۹٠-٩]+)?\s*(?:GB|MB|TB|KB|گیگ|مگ|ترابایت)""",
        RegexOption.IGNORE_CASE,
    )

    /** Words that only appear when the remark is describing the account. */
    private val INFO_WORD = Regex(
        """(remaining|left|expire[sd]?|traffic|usage|باقی|مانده|حجم|انقضا|ترافیک|مصرف)""",
        RegexOption.IGNORE_CASE,
    )

    fun isInfoEntry(name: String, username: String?): Boolean {
        val text = name.trim()
        if (text.isEmpty()) return false

        val user = username?.trim().orEmpty()
        if (user.isNotEmpty() && text.contains(user, ignoreCase = true)) return true

        return TRAFFIC_AMOUNT.containsMatchIn(text) && INFO_WORD.containsMatchIn(text)
    }

    fun visible(configs: List<ConfigDto>, username: String?): List<ConfigDto> =
        configs.filterNot { isInfoEntry(it.name, username) }
}
