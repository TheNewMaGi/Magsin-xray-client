package com.magsin.vpn.data.local

import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.domain.model.Subscription

fun ServerEntity.toDomain() = ServerConfig(
    id = id,
    name = name,
    protocol = protocol,
    address = address,
    port = port,
    transport = transport,
    security = security,
    countryCode = countryCode,
    rawLink = rawLink,
    pingMs = pingMs,
)

fun SubscriptionEntity.toDomain() = Subscription(
    username = username,
    planNote = planNote,
    status = status,
    usedBytes = usedBytes,
    limitBytes = limitBytes,
    expireAtMillis = expireAtMillis,
    daysLeft = daysLeft,
    canConnect = canConnect,
    blockReason = blockReason,
)
