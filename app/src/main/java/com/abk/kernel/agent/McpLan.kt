package com.abk.kernel.agent

import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

/** Address discovery is for client URLs and certificate SANs, never a prerequisite for binding. */
internal class McpLan(https: Boolean, addresses: List<Inet4Address> = discover()) {
    private val hosts = addresses.filterNot { it.isAnyLocalAddress || it.isLoopbackAddress || it.isMulticastAddress }
        .mapNotNull { it.hostAddress }.distinct() + "127.0.0.1"
    val tls = if (https) McpTls(hosts) else null

    fun urls(port: Int): List<String> = hosts.map { host ->
        val scheme = if (tls == null) "http" else "https"
        "$scheme://$host:$port/mcp"
    }

    fun acceptsHost(host: String?): Boolean {
        if (host == "localhost" || host in hosts) return true
        // A new address can be used without restarting HTTP. For TLS it needs a new SAN.
        if (tls != null || host == null || host == "0.0.0.0") return false
        val parts = host.split('.')
        return parts.size == 4 && parts.all { part ->
            part.toIntOrNull()?.let { it in 0..255 && it.toString() == part } == true
        }
    }

    companion object {
        private fun discover(): List<Inet4Address> = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .sortedBy { iface ->
                    when {
                        iface.name.startsWith("wlan") -> 0
                        iface.name.startsWith("eth") || iface.name.startsWith("ap") -> 1
                        else -> 2
                    }
                }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
        }.getOrDefault(emptyList())
    }
}

/** Only the public PEM leaves this session. HTTP never initializes the TLS provider. */
internal class McpTls(hosts: List<String>) {
    private val identity = HeldCertificate.Builder()
        .commonName("ABK MCP")
        .addSubjectAlternativeName("localhost")
        .apply { hosts.forEach { addSubjectAlternativeName(it) } }
        .duration(24, TimeUnit.HOURS)
        .build()
    val certificate = identity.certificatePem()
    private val tls = HandshakeCertificates.Builder().heldCertificate(identity)
        .build().sslContext()
    val socketFactory = tls.serverSocketFactory
    val protocols = tls.supportedSSLParameters.protocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
}
