package dev.suriya.synccore

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Uses the phone's DNS first. Some networks' resolvers don't answer for github.com (browsers
 * hide this by using their own secure DNS), so when the system lookup fails this asks
 * Cloudflare, then Google, over DNS-over-HTTPS. Only the hostname is sent.
 */
class FallbackDns(bootstrapClient: OkHttpClient) : Dns {
    private val resolvers: List<Dns> = listOf(
        doh(bootstrapClient, "https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.0.0.1"),
        doh(bootstrapClient, "https://dns.google/dns-query", "8.8.8.8", "8.8.4.4"),
    )

    override fun lookup(hostname: String): List<InetAddress> {
        val systemError = try {
            return Dns.SYSTEM.lookup(hostname)
        } catch (e: UnknownHostException) {
            e
        }
        for (resolver in resolvers) {
            try {
                val found = resolver.lookup(hostname)
                if (found.isNotEmpty()) return found
            } catch (_: Exception) {
                // Try the next resolver.
            }
        }
        throw systemError
    }

    private fun doh(client: OkHttpClient, url: String, vararg bootstrap: String): Dns =
        DnsOverHttps.Builder()
            .client(client)
            .url(url.toHttpUrl())
            // Fixed IPs, so reaching the resolver doesn't itself need DNS.
            .bootstrapDnsHosts(bootstrap.map { InetAddress.getByName(it) })
            .includeIPv6(true)
            .build()
}
