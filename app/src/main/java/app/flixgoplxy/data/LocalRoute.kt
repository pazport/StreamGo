package app.flixgoplxy.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Pictures and library information go to the server's local-network address when this
 * device is on the same network. If that address doesn't answer, the request goes to the
 * usual address instead, and [onFailed] is told so the local one stops being used.
 */
class LocalRoute(
    private val main: () -> PlexClient.Server?,
    private val local: () -> HttpUrl?,
    private val onFailed: (host: String, why: String) -> Unit,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val mainUrl = main()?.uri?.toHttpUrlOrNull() ?: return chain.proceed(req)
        if (req.url.host != mainUrl.host || req.url.port != mainUrl.port || req.url.scheme != mainUrl.scheme)
            return chain.proceed(req)
        val to = local() ?: return chain.proceed(req)
        val moved = req.newBuilder()
            .url(req.url.newBuilder().scheme(to.scheme).host(to.host).port(to.port).build()).build()
        val why: String = try {
            val res = chain.withConnectTimeout(3, TimeUnit.SECONDS).proceed(moved)
            if (res.code !in 502..504) return res
            res.close()
            "HTTP ${res.code}"
        } catch (e: IOException) {
            if (chain.call().isCanceled()) throw e
            e.message ?: e.javaClass.simpleName
        }
        onFailed(to.host, why)
        return chain.proceed(req)
    }
}
