package io.github.nodyssey.ios

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import coil3.network.cachecontrol.CacheControlCacheStrategy
import io.github.nodyssey.core.NodeSeekSite
import io.github.plaza.core.net.NSDataSource
import io.github.plaza.core.net.executeBytes
import io.github.plaza.core.net.imageUrlRequest
import io.github.plaza.core.toNSData
import io.github.plaza.designsys.image.LongLivedImageCacheStrategy
import io.github.plaza.designsys.image.WifiOnlyImagePolicy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okio.Buffer
import okio.Path.Companion.toPath
import okio.buffer
import platform.Foundation.NSURLSession
import kotlin.time.Clock

/**
 * The app's image loader, built on the app's own session.
 *
 * `:app` hands Coil its `OkHttpClient` for one reason, and it is the same reason here: an avatar
 * behind Cloudflare is served to a request carrying the session's cookies, `User-Agent` and
 * `Accept-Language`, and refused to one that carries none of them. A second HTTP client would be a
 * second identity.
 *
 * `coil-core` on this platform ships **no** network fetcher at all, so an app that installs none
 * draws every remote image as a failure. What it does ship is the [NetworkClient] interface, which is
 * four methods' worth of surface over "send a request, read a body" — small enough that satisfying it
 * from `NSURLSession` is cheaper than adding an HTTP client to the repository to satisfy it for us.
 */
internal fun nodysseyImageLoader(context: PlatformContext, container: IosAppContainer): ImageLoader =
    nodysseyImageLoader(
        context,
        container.settingsRepository.settings.map { it.imagesOnWifiOnly }.distinctUntilChanged(),
    ) { container.urlSession }

@OptIn(coil3.annotation.ExperimentalCoilApi::class)
internal fun nodysseyImageLoader(
    context: PlatformContext,
    imagesOnWifiOnly: Flow<Boolean>,
    session: () -> NSURLSession,
): ImageLoader {
    val policy = WifiOnlyImagePolicy(imagesOnWifiOnly, ImageNetworkMonitor::hasUnmeteredNetwork)
    return ImageLoader
        .Builder(context)
        .components {
            add(policy)
            add(
                NetworkFetcher.Factory(
                    networkClient = { UrlSessionNetworkClient(session, policy) },
                    // Not the default one, and `NodysseyApp.kt` in `:app` gives the argument at
                    // length: Coil's default strategy hands back the cached response whenever there
                    // is one and never asks the server about it. That is invisible for an attachment
                    // — its URL changes when its bytes do — and wrong for an avatar, which the site
                    // serves from `/avatar/<uid>.png` for the life of the account, so changing your
                    // picture would change nothing in the app forever. The wrapper is the other half
                    // of that argument — see [LongLivedImageCacheStrategy], which is where the cost
                    // of honouring the site's own four hours to the letter is written down.
                    cacheStrategy = {
                        policy.cacheStrategy(
                            LongLivedImageCacheStrategy(
                                delegate = CacheControlCacheStrategy(),
                                isLongLived = NodeSeekSite::isAvatarUrl,
                            ),
                        )
                    },
                ),
            )
            // An account that never uploaded a picture is served a generated cartoon *SVG* from
            // `/avatar/<uid>.png` — the extension lies, the `Content-Type` does not. Without an SVG
            // decoder every such user wears an initial instead, which is exactly what the first run
            // of this shell drew.
            //
            // [IosSvgDecoder] rather than Coil's own, and for the same shape of reason `:app` passes
            // its `CompatSvgParser`: the renderer this platform gets by default cannot draw the whole
            // language. It draws no `<text>` and no `<image>`, so an IP card in a readme and every
            // shields.io badge came out as an empty frame. That decoder keeps Coil's for the documents
            // Skia does draw and sends the rest through WebKit.
            add(IosSvgDecoder.Factory())
        }
        .diskCache {
            DiskCache
                .Builder()
                // Caches, not Application Support: these are re-fetchable and the system is welcome
                // to reclaim them. The offline library's own pictures are the ones that must not be —
                // see `IosOfflineFileStore`.
                .directory(requireNotNull(cachesDirectory().path).toPath() / "image_cache")
                .build()
        }
        .build()
}

/** [NetworkClient] on the app's session, preserving Coil's revalidation and cancellation semantics. */
private class UrlSessionNetworkClient(
    private val session: () -> NSURLSession,
    private val policy: WifiOnlyImagePolicy,
) : NetworkClient {
    override suspend fun <T> executeRequest(
        request: NetworkRequest,
        block: suspend (response: NetworkResponse) -> T,
    ): T {
        policy.checkNetworkRequest(request)
        currentCoroutineContext().ensureActive()
        val call = imageUrlRequest(
            url = request.url,
            method = request.method,
            headers = request.headers.asMap().flatMap { (name, values) -> values.map { name to it } },
            body = request.body?.let { body -> Buffer().also { body.writeTo(it) }.readByteArray().toNSData() },
        )
        val requestMillis = Clock.System.now().toEpochMilliseconds()
        val fetched = session().executeBytes(call)
        val responseMillis = Clock.System.now().toEpochMilliseconds()
        val body = NetworkResponseBody(NSDataSource(fetched.data).buffer())
        try {
            currentCoroutineContext().ensureActive()
            return block(
                NetworkResponse(
                    code = fetched.statusCode,
                    requestMillis = requestMillis,
                    responseMillis = responseMillis,
                    headers = NetworkHeaders.Builder()
                        .apply { fetched.headers.forEach { (name, value) -> add(name, value) } }
                        .build(),
                    body = body,
                ),
            )
        } finally {
            // Pinned Coil 3.6.3 drains this body to disk or to its own Buffer BEFORE block returns;
            // the returned ImageSource owns that snapshot/Buffer, not this Source. The real-fetcher
            // regression exercises disabled/absent disk cache with a genuinely closeable file Source.
            // Keep closing here, including on cancellation and failed cache writes.
            body.close()
        }
    }
}
