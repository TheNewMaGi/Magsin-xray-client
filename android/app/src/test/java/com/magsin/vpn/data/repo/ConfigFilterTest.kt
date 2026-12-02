package com.magsin.vpn.data.repo

import com.magsin.vpn.data.remote.dto.ConfigDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigFilterTest {

    private fun config(name: String) = ConfigDto(
        id = "cfg_$name",
        name = name,
        protocol = "vless",
        address = "de1.example.com",
        port = "443",
        transport = "ws",
        security = "tls",
        countryCode = "DE",
        rawLink = "vless://demo@de1.example.com:443",
    )

    @Test
    fun hidesEntryWithUsername() {
        assertTrue(ConfigFilter.isInfoEntry("user_1042 | Germany", "user_1042"))
        assertTrue(ConfigFilter.isInfoEntry("USER_1042 · 12.4 GB left", "user_1042"))
    }

    @Test
    fun hidesEntryWithRemainingTraffic() {
        assertTrue(ConfigFilter.isInfoEntry("12.4 GB remaining", null))
        assertTrue(ConfigFilter.isInfoEntry("حجم باقی‌مانده: ۸ گیگ", null))
        assertTrue(ConfigFilter.isInfoEntry("Traffic left 512 MB", null))
    }

    @Test
    fun keepsRealServerNames() {
        assertFalse(ConfigFilter.isInfoEntry("آلمان · فرانکفورت", "user_1042"))
        assertFalse(ConfigFilter.isInfoEntry("🇳🇱 NL-01 | 10 GB", null))
        assertFalse(ConfigFilter.isInfoEntry("DE - Frankfurt", null))
    }

    @Test
    fun keepsEmptyNamesOutOfTheFilter() {
        assertFalse(ConfigFilter.isInfoEntry("   ", "user_1042"))
    }

    @Test
    fun visibleDropsOnlyInfoEntries() {
        val list = listOf(
            config("user_1042 · 12.4 GB left"),
            config("Germany"),
            config("12 GB remaining"),
            config("Netherlands"),
        )

        val visible = ConfigFilter.visible(list, "user_1042")

        assertEquals(listOf("Germany", "Netherlands"), visible.map { it.name })
    }

    @Test
    fun usernameMatchIgnoresCase() {
        assertTrue(ConfigFilter.isInfoEntry("User_1042 - account", "user_1042"))
    }
}
