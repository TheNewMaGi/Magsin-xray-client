package com.magsin.vpn.data.fake

import com.magsin.vpn.data.local.ServerEntity
import com.magsin.vpn.data.local.SubscriptionEntity

/**
 * Seed data for UI development (stage 3), matching the reference screens.
 * Enabled with -PmagsinUseFakeData=true.
 */
object FakeData {

    private const val GB = 1024L * 1024L * 1024L

    fun servers(): List<ServerEntity> = listOf(
        ServerEntity(
            id = "fake_de",
            name = "آلمان · فرانکفورت",
            protocol = "vless",
            address = "de1.magsin.example",
            port = 443,
            transport = "tcp",
            security = "reality",
            countryCode = "DE",
            rawLink = "vless://demo@de1.magsin.example:443?type=tcp&security=reality",
            pingMs = 48,
            sortOrder = 0,
        ),
        ServerEntity(
            id = "fake_nl",
            name = "هلند · آمستردام",
            protocol = "vless",
            address = "nl1.magsin.example",
            port = 8443,
            transport = "ws",
            security = "tls",
            countryCode = "NL",
            rawLink = "vless://demo@nl1.magsin.example:8443?type=ws&security=tls",
            pingMs = 52,
            sortOrder = 1,
        ),
        ServerEntity(
            id = "fake_tr",
            name = "ترکیه · استانبول",
            protocol = "trojan",
            address = "tr1.magsin.example",
            port = 443,
            transport = "tcp",
            security = "tls",
            countryCode = "TR",
            rawLink = "trojan://demo@tr1.magsin.example:443?type=tcp&security=tls",
            pingMs = 61,
            sortOrder = 2,
        ),
        ServerEntity(
            id = "fake_fi",
            name = "فنلاند · هلسینکی",
            protocol = "vmess",
            address = "fi1.magsin.example",
            port = 2053,
            transport = "grpc",
            security = "tls",
            countryCode = "FI",
            rawLink = "vmess://demo",
            pingMs = 74,
            sortOrder = 3,
        ),
        ServerEntity(
            id = "fake_se",
            name = "سوئد · استکهلم",
            protocol = "ss",
            address = "se1.magsin.example",
            port = 8388,
            transport = "tcp",
            security = "none",
            countryCode = "SE",
            rawLink = "ss://demo",
            pingMs = 88,
            sortOrder = 4,
        ),
    )

    fun subscription(): SubscriptionEntity {
        val now = System.currentTimeMillis()
        return SubscriptionEntity(
            username = "user_1042",
            planNote = "پلن ۵۰ گیگ · ماهانه",
            status = "active",
            usedBytes = (18.4 * GB).toLong(),
            limitBytes = 50 * GB,
            expireAtMillis = now + 12L * 24 * 60 * 60 * 1000,
            daysLeft = 12,
            canConnect = true,
            blockReason = null,
            updatedAtMillis = now,
        )
    }
}
