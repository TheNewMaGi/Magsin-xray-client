package com.magsin.vpn.data.repo

import com.magsin.vpn.data.remote.dto.ConfigDto

/**
 * Panels often inject an extra "config" entry into a subscription whose remark
 * is account information ("user_1042 · 12.4 GB left") instead of a real server.
 * It is a valid share link, so the parser keeps it, but connecting to one makes
 * no sense and the row just repeats what the Home header already shows.
 *
 * The remark is user-configurable, though, and may contain the username or a
 * traffic amount for a *real* server too ("user_1042 | Germany"). Matching on
 * those tokens alone drops servers the customer should see, so instead the
 * whole remark is stripped of every account-metadata token: if a meaningful
 * word is left, the entry is a real server.
 */
object ConfigFilter {

    /** "12.4 GB", "512MB", "۳ گیگ" ... */
    private val TRAFFIC_AMOUNT = Regex(
        """[0-9۰-۹٠-٩]+(?:[.,][0-9۰-۹٠-٩]+)?\s*(?:GB|MB|TB|KB|گیگ|مگ|ترابایت)""",
        RegexOption.IGNORE_CASE,
    )

    /** "12 days", "۳ روز" - the remaining-time part of the info remark. */
    private val DAYS = Regex(
        """[0-9۰-۹٠-٩]+\s*(?:days?|روز)""",
        RegexOption.IGNORE_CASE,
    )

    /** Words that only appear when the remark is describing the account. */
    private val INFO_WORD = Regex(
        """(remaining|left|expire[sd]?|traffic|usage|days?|باقی|مانده|حجم|انقضا|ترافیک|مصرف|روز)""",
        RegexOption.IGNORE_CASE,
    )

    /** Labels a panel may put around the account info, never a server name. */
    private val LABEL_WORD = Regex(
        """(magsin|vpn|config|account|plan|حساب|کانفیگ|اشتراک|اکانت|پلن)""",
        RegexOption.IGNORE_CASE,
    )

    private val DIGITS = Regex("""[0-9۰-۹٠-٩]""")

    fun isInfoEntry(name: String, username: String?): Boolean {
        val text = name.trim()
        if (text.isEmpty()) return false

        val user = username?.trim().orEmpty()
        var residual = text
        if (user.isNotEmpty()) residual = residual.replace(user, " ", ignoreCase = true)
        residual = residual
            .replace(TRAFFIC_AMOUNT, " ")
            .replace(DAYS, " ")
            .replace(INFO_WORD, " ")
            .replace(LABEL_WORD, " ")

        // A real server remark ("Germany", "آلمان · فرانکفورت") still has a
        // meaningful word after the account tokens are removed.
        if (residual.any { it.isLetter() }) return false

        // Only account metadata is left. Treat it as the info entry when it
        // actually carries an account signal, so a bare username, an empty
        // remark or a flag-plus-index name ("🇩🇪 12") never hides anything.
        val mentionsUser = user.isNotEmpty() && text.contains(user, ignoreCase = true)
        return TRAFFIC_AMOUNT.containsMatchIn(text) ||
            DAYS.containsMatchIn(text) ||
            INFO_WORD.containsMatchIn(text) ||
            (mentionsUser && DIGITS.containsMatchIn(text))
    }

    fun visible(configs: List<ConfigDto>, username: String?): List<ConfigDto> =
        configs.filterNot { isInfoEntry(it.name, username) }
}
