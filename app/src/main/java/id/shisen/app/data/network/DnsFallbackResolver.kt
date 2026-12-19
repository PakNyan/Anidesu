package id.shisen.app.data.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit

class DnsFallbackResolver(bootstrapClient: OkHttpClient) : Dns {
    private val cfDoh: DnsOverHttps? = runCatching {
        DnsOverHttps.Builder()
            .client(bootstrapClient.newBuilder().connectTimeout(4, TimeUnit.SECONDS).build())
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1")
            )
            .build()
    }.getOrNull()

    private val googleDoh: DnsOverHttps? = runCatching {
        DnsOverHttps.Builder()
            .client(bootstrapClient.newBuilder().connectTimeout(4, TimeUnit.SECONDS).build())
            .url("https://dns.google/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("8.8.8.8"),
                InetAddress.getByName("8.8.4.4")
            )
            .build()
    }.getOrNull()

    private val hardcodedIps: Map<String, String> = mapOf(
        "hls.dramahot.top" to "93.123.109.210",
        "zokoanime.video" to "5.253.86.249",
        "drama1.cfd" to "104.21.21.54"
    )

    override fun lookup(hostname: String): List<InetAddress> {
        val low = hostname.lowercase(Locale.US)
        if (!HttpClientProvider.isLoopbackHost(low) && !HttpClientProvider.isNetworkAvailable()) {
            throw UnknownHostException("Offline: $hostname")
        }
        if (low.endsWith(".cloudflare-dns.com") || low == "dns.google" || low == "1.1.1.1" || low == "8.8.8.8") {
            return Dns.SYSTEM.lookup(hostname)
        }

        val preferDohFirst = DynamicBlockedHosts.isBlocked(low)
        if (preferDohFirst) {
            resolveViaDoh(hostname)?.let { return it }
        }

        val sys = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrNull()
        if (sys != null && sys.isNotEmpty() && !containsSinkholeIp(sys)) {
            return sys
        }

        if (sys != null && containsSinkholeIp(sys)) {
            DynamicBlockedHosts.markBlocked(low)
        }

        resolveViaDoh(hostname)?.let { return it }

        hardcodedIps[low]?.let { ip ->
            runCatching { return listOf(InetAddress.getByName(ip)) }
        }

        if (sys != null && sys.isNotEmpty()) return sys
        throw UnknownHostException("Unable to resolve host: $hostname")
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress>? {
        val cf = runCatching { cfDoh?.lookup(hostname) }.getOrNull()
        if (!cf.isNullOrEmpty() && !containsSinkholeIp(cf)) return cf

        val gg = runCatching { googleDoh?.lookup(hostname) }.getOrNull()
        if (!gg.isNullOrEmpty() && !containsSinkholeIp(gg)) return gg
        return null
    }

    private fun containsSinkholeIp(addresses: List<InetAddress>): Boolean {
        for (addr in addresses) {
            if (addr is Inet4Address) {
                val ip = addr.hostAddress ?: continue
                if (ip.startsWith("10.") || ip.startsWith("127.") || ip.startsWith("192.168.") || ip.startsWith("118.98.")) {
                    return true
                }
            }
        }
        return false
    }
}
