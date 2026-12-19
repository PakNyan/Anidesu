package id.shisen.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

object HttpClientProvider {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val CACHE_SIZE_BYTES = 50L * 1024L * 1024L

    @Volatile
    private var sharedClient: OkHttpClient? = null

    @Volatile
    private var appContext: Context? = null

    fun prepare(context: Context) {
        appContext = context.applicationContext
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (sharedClient == null) {
            synchronized(this) {
                if (sharedClient == null) {
                    sharedClient = buildClient(context.applicationContext)
                }
            }
        }
    }

    fun getClient(): OkHttpClient {
        sharedClient?.let { return it }
        synchronized(this) {
            sharedClient?.let { return it }
            val built = buildClient(appContext)
            sharedClient = built
            return built
        }
    }

    fun clearDiskCache() {
        runCatching { sharedClient?.cache?.evictAll() }
    }

    fun getDiskCacheSizeBytes(): Long {
        return runCatching { sharedClient?.cache?.size() ?: 0L }.getOrDefault(0L)
    }

    fun isLoopbackHost(hostname: String): Boolean {
        val low = hostname.trim().lowercase(Locale.US)
        return low == "localhost" || low == "127.0.0.1" || low == "::1"
    }

    fun isNetworkAvailable(context: Context? = appContext): Boolean {
        val ctx = (context ?: appContext)?.applicationContext ?: return true
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return@runCatching false
                val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        }.getOrDefault(true)
    }

    private fun buildClient(context: Context?): OkHttpClient {
        val bootstrapClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        val dnsResolver = DnsFallbackResolver(bootstrapClient)
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as KeyStore?)
        }
        val trustManager = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), null)
        }
        val desyncFactory = DesyncSSLSocketFactory(sslContext.socketFactory)

        val builder = OkHttpClient.Builder()
            .dns(dnsResolver)
            .sslSocketFactory(desyncFactory, trustManager)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(Interceptor { chain ->
                val orig = chain.request()
                val reqBuilder = orig.newBuilder()
                if (orig.header("User-Agent").isNullOrBlank()) {
                    reqBuilder.header("User-Agent", USER_AGENT)
                }
                val host = orig.url.host.lowercase(Locale.US)
                if (NetworkConfig.isMegaCdnHost(host)) {
                    val resolvedRef = orig.header("Referer")
                        ?: NetworkConfig.resolveAppropriateReferer(host, null, orig.url.toString())
                    if (orig.header("Referer").isNullOrBlank() && resolvedRef.isNotBlank()) {
                        reqBuilder.header("Referer", resolvedRef)
                    }
                    if (orig.header("Origin").isNullOrBlank() && resolvedRef.isNotBlank()) {
                        reqBuilder.header("Origin", resolvedRef.trimEnd('/'))
                    }
                }
                val resp: Response = chain.proceed(reqBuilder.build())
                resp
            })

        if (context != null) {
            val cacheDir = File(context.cacheDir, "okhttp_http_cache")
            if (!cacheDir.exists()) cacheDir.mkdirs()
            builder.cache(Cache(cacheDir, CACHE_SIZE_BYTES))
        }
        return builder.build()
    }
}
