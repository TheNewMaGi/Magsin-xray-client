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
    fun hidesEntryWithUsernameAndAccountInfo() {
        assertTrue(ConfigFilter.isInfoEntry("user_1042 | 12 days left", "user_1042"))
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
    fun keepsRealServerThatAlsoMentionsTheUsername() {
        // The panel may put the username in every host remark; only the entry
        // that is pure account metadata should be dropped.
        assertFalse(ConfigFilter.isInfoEntry("user_1042 | Germany", "user_1042"))
        assertFalse(ConfigFilter.isInfoEntry("user_1042@Magsin · Amsterdam", "user_1042"))
    }

    @Test
    fun keepsRealServerWithQuotaOrTrafficInItsName() {
        assertFalse(ConfigFilter.isInfoEntry("Magsin | Germany | 50 GB Traffic", null))
        assertFalse(ConfigFilter.isInfoEntry("🇩🇪 Frankfurt · 10 GB left", null))
        assertFalse(ConfigFilter.isInfoEntry("Plan DE-01 | 50GB", null))
    }

    @Test
    fun hidesAccountEntryWithoutUnits() {
        assertTrue(ConfigFilter.isInfoEntry("user_1042 | 12 days", "user_1042"))
        assertTrue(ConfigFilter.isInfoEntry("Magsin VPN | 30GB", "user_1042"))
        assertTrue(ConfigFilter.isInfoEntry("12 روز", "user_1042"))
    }

    @Test
    fun keepsFlagAndIndexNames() {
        assertFalse(ConfigFilter.isInfoEntry("🇩🇪 12", "user_1042"))
        assertFalse(ConfigFilter.isInfoEntry("🇳🇱 01", null))
        assertFalse(ConfigFilter.isInfoEntry("12", null))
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
