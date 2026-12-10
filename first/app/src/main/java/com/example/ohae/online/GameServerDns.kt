package com.example.ohae.online

import okhttp3.Dns
import java.net.InetAddress

/** The dedicated VPS is stable; retain the HTTPS hostname for SNI and certificate validation. */
internal class GameServerDns(
    private val platformDns: Dns = Dns.SYSTEM,
    private val vpsAddress: InetAddress = InetAddress.getByAddress(byteArrayOf(82, 146.toByte(), 54, 14))
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        if (hostname.equals("nikita-kan.ru", ignoreCase = true)) listOf(vpsAddress)
        else platformDns.lookup(hostname)
}
