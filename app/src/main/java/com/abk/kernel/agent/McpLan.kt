package com.abk.kernel.agent

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.Inet4Address
import java.util.concurrent.TimeUnit

/** One certificate per listener. Only the public PEM is shared with the client. */
internal class McpLan private constructor(val address: String) {
    private val identity = HeldCertificate.Builder()
        .commonName("ABK MCP")
        .addSubjectAlternativeName(address)
        .duration(24, TimeUnit.HOURS)
        .build()
    val certificate = identity.certificatePem()
    private val tls = HandshakeCertificates.Builder().heldCertificate(identity)
        .build().sslContext()
    val socketFactory = tls.serverSocketFactory
    val protocols = tls.supportedSSLParameters.protocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()

    companion object {
        fun forWifi(context: Context): McpLan {
            val connectivity = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
            val network = checkNotNull(connectivity.activeNetwork)
            val caps = checkNotNull(connectivity.getNetworkCapabilities(network))
            check(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            val ip = connectivity.getLinkProperties(network)?.linkAddresses
                ?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
            return forAddress(checkNotNull(ip))
        }

        internal fun forAddress(ip: Inet4Address): McpLan {
            require(ip.isSiteLocalAddress || ip.isLoopbackAddress)
            return McpLan(checkNotNull(ip.hostAddress))
        }
    }
}
