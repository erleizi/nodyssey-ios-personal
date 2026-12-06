package io.github.plaza.designsys.image

import coil3.Extras
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.network.CacheStrategy
import coil3.network.HttpException
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.CachePolicy
import coil3.request.ImageResult
import coil3.request.Options
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Wi-Fi policy for clients (such as NSURLSession) that do not implement HTTP's only-if-cached.
 *
 * Keep the cache lookup in Coil. Throwing before proceeding would hide cached pictures too; merely
 * setting networkCachePolicy would still send a request with NSURLSession. The extra joins those
 * two boundaries without relabelling a corrupt cached image as a deliberately skipped download.
 */
class WifiOnlyImagePolicy(
    private val imagesOnWifiOnly: Flow<Boolean>,
    private val hasUnmeteredNetwork: suspend () -> Boolean,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val original = chain.request
        val url = original.data.toString()
        val remote = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
        val deferred = remote && !original.getExtra(AllowMeteredImage) &&
            imagesOnWifiOnly.first() && !hasUnmeteredNetwork()
        val request = if (deferred) {
            original.newBuilder()
                .networkCachePolicy(CachePolicy.DISABLED)
                .apply { extras[DeferredByWifiPolicy] = true }
                .build()
        } else {
            original
        }
        return chain.withRequest(request).proceed()
    }

    /** A stored picture is usable offline even when its HTTP freshness requires revalidation. */
    fun cacheStrategy(delegate: CacheStrategy): CacheStrategy =
        object : CacheStrategy {
            override suspend fun read(
                cacheResponse: NetworkResponse,
                networkRequest: NetworkRequest,
                options: Options,
            ): CacheStrategy.ReadResult =
                if (networkRequest.extras[DeferredByWifiPolicy] == true &&
                    (cacheResponse.code in 200..299 || cacheResponse.code == 304)
                ) {
                    CacheStrategy.ReadResult(cacheResponse)
                } else {
                    delegate.read(cacheResponse, networkRequest, options)
                }

            override suspend fun write(
                cacheResponse: NetworkResponse?,
                networkRequest: NetworkRequest,
                networkResponse: NetworkResponse,
                options: Options,
            ): CacheStrategy.WriteResult = delegate.write(cacheResponse, networkRequest, networkResponse, options)
        }

    /** Must run at the transport boundary, after Coil has had the opportunity to read its cache. */
    fun checkNetworkRequest(request: NetworkRequest) {
        if (request.extras[DeferredByWifiPolicy] == true) throw ImagesDeferredException()
        // Also honour a caller's explicit cache-only request when the Wi-Fi preference is off.
        // NSURLSession otherwise treats this directive as a header to send, not a network veto.
        if (request.headers.getAll("Cache-Control").any { value ->
                value.split(',').any { it.trim().equals("only-if-cached", ignoreCase = true) }
            }
        ) {
            throw HttpException(NetworkResponse(code = 504))
        }
    }

    private companion object {
        val DeferredByWifiPolicy = Extras.Key(default = false)
    }
}
