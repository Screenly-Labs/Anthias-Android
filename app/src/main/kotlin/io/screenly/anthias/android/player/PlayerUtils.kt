package io.screenly.anthias.android.player

import io.screenly.anthias.android.backend.server.SERVER_PORT
import java.net.Inet4Address
import java.net.NetworkInterface

fun getLocalIp(): String {
    val ip = NetworkInterface.getNetworkInterfaces()
        ?.toList()
        ?.filter { !it.isLoopback && it.isUp }
        ?.flatMap { it.inetAddresses.toList() }
        ?.filterIsInstance<Inet4Address>()
        ?.firstOrNull()
        ?.hostAddress
        ?: return "device-ip:$SERVER_PORT"
    return "$ip:$SERVER_PORT"
}
