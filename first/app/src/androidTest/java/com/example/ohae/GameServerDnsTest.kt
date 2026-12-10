package com.example.ohae

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.online.GameServerDns
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLPeerUnverifiedException

@RunWith(AndroidJUnit4::class)
class GameServerDnsTest {
    private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private val unavailable = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException(hostname)
    }

    @Test fun gameHostUsesVpsEvenWhenPlatformDnsCannotResolveIt() {
        val dns = GameServerDns(unavailable)
        assertEquals("82.146.54.14", dns.lookup("nikita-kan.ru").single().hostAddress)
        assertEquals("82.146.54.14", dns.lookup("NIKITA-KAN.RU").single().hostAddress)
    }

    @Test fun unrelatedHostUsesPlatformDns() {
        var requested: String? = null
        val dns = GameServerDns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                requested = hostname
                return listOf(loopback)
            }
        })
        assertEquals(listOf(loopback), dns.lookup("example.org"))
        assertEquals("example.org", requested)
    }

    @Test fun similarOrUnrelatedUnknownNamesNeverUseGameVps() {
        val dns = GameServerDns(unavailable)
        for (host in listOf("example.invalid", "nikita-kan.ru.example.invalid", "www.nikita-kan.ru")) {
            try { dns.lookup(host); fail("Unexpected game route for $host") }
            catch (_: UnknownHostException) { }
        }
    }

    private fun https(certificateHost: String, check: (OkHttpClient, String) -> Unit) {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName(certificateHost).build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trustedTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            server.start(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 0)
            server.enqueue(MockResponse().setBody("ok"))
            val client = OkHttpClient.Builder().dns(GameServerDns(unavailable, loopback))
                .sslSocketFactory(trustedTls.sslSocketFactory(), trustedTls.trustManager)
                .callTimeout(5, TimeUnit.SECONDS).build()
            try { check(client, "https://nikita-kan.ru:${server.port}/health") }
            finally { client.dispatcher.cancelAll(); client.connectionPool.evictAll() }
        }
    }

    @Test fun fixedIpRouteRetainsHttpsHostAndAcceptsMatchingCertificate() = https("nikita-kan.ru") { client, url ->
        client.newCall(Request.Builder().url(url).build()).execute().use {
            assertTrue(it.isSuccessful)
            assertEquals("ok", it.body!!.string())
            assertEquals("nikita-kan.ru", it.request.url.host)
            assertNotNull(it.handshake)
        }
    }

    @Test fun fixedIpRouteStillRejectsCertificateForAnotherHost() = https("localhost") { client, url ->
        try {
            client.newCall(Request.Builder().url(url).build()).execute().close()
            fail("A certificate for localhost must not authorize nikita-kan.ru")
        } catch (_: SSLPeerUnverifiedException) { }
    }
}
