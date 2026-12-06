package io.github.plaza.designsys.image

import coil3.ColorImage
import coil3.PlatformContext
import coil3.fetch.SourceFetchResult
import coil3.intercept.Interceptor
import coil3.network.CacheStrategy
import coil3.network.ConcurrentRequestStrategy
import coil3.network.ConnectivityChecker
import coil3.network.HttpException
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toPath
import okio.buffer
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class WifiOnlyImagePolicyTest {
    private val context = PlatformContext.INSTANCE
    private val settings = MutableStateFlow(true)
    private var unmetered = false
    private val policy = WifiOnlyImagePolicy(settings) { unmetered }
    private fun request() = ImageRequest.Builder(context).data("https://example.invalid/image.png").build()

    @Test
    fun cacheMissIsDeferredBeforeTheTransportCanSendAnything() = runTest {
        var sent = false
        assertFailsWith<ImagesDeferredException> {
            policy.intercept(
                TestChain(request()) { request ->
                    policy.checkNetworkRequest(request.networkRequest())
                    sent = true
                    success(request)
                },
            )
        }
        assertEquals(false, sent)
    }

    @Test
    fun cachedSuccessSurvivesAndCachedDecodeFailureIsNotMislabelled() = runTest {
        val cached = success(request())
        assertSame(cached, policy.intercept(TestChain(request()) { cached }))
        val corrupt = ErrorResult(null, request(), IOException("corrupt cached image"))
        assertSame(corrupt, policy.intercept(TestChain(request()) { corrupt }))
    }

    @Test
    fun manualLoadAndChangedNetworkAndChangedSettingRecoverOnTheNextRequest() = runTest {
        var sent = 0
        suspend fun load(request: ImageRequest) = policy.intercept(
            TestChain(request) {
                policy.checkNetworkRequest(it.networkRequest())
                sent++
                success(it)
            },
        )
        assertFailsWith<ImagesDeferredException> { load(request()) }
        load(request().newBuilder().allowMeteredImage(true).build())
        unmetered = true
        load(request())
        unmetered = false
        settings.value = false
        load(request())
        assertEquals(3, sent)
    }

    @Test
    fun staleAndPreviouslyRevalidatedCacheAreReadableWhileNetworkIsForbidden() = runTest {
        val delegate = object : CacheStrategy {
            override suspend fun read(
                cacheResponse: NetworkResponse,
                networkRequest: NetworkRequest,
                options: Options,
            ) = CacheStrategy.ReadResult(networkRequest)

            override suspend fun write(
                cacheResponse: NetworkResponse?,
                networkRequest: NetworkRequest,
                networkResponse: NetworkResponse,
                options: Options,
            ) = CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
        }
        policy.intercept(
            TestChain(request()) { deferred ->
                assertEquals(CachePolicy.DISABLED, deferred.networkCachePolicy)
                assertEquals(CachePolicy.ENABLED, deferred.diskCachePolicy)
                val strategy = policy.cacheStrategy(delegate)
                val network = deferred.networkRequest()
                val options = Options(context)
                for (code in listOf(200, 304)) {
                    val cached = NetworkResponse(code = code)
                    val result = strategy.read(cached, network, options)
                    assertSame(cached, result.response)
                    assertNull(result.request)
                }
                // A cached HTTP failure is not turned into a successfully drawable picture.
                assertNull(strategy.read(NetworkResponse(code = 404), network, options).response)
                success(deferred)
            },
        )
        // Normal Wi-Fi requests still revalidate rather than silently reusing stale pictures.
        assertNull(policy.cacheStrategy(delegate).read(NetworkResponse(), request().networkRequest(), Options(context)).response)
    }

    @Test
    fun explicitOnlyIfCachedNeverEscapesToNSURLSessionEvenWithPreferenceDisabled() {
        settings.value = false
        val request = NetworkRequest(
            url = "https://example.invalid/image.png",
            headers = NetworkHeaders.Builder().add("Cache-Control", "max-age=0, ONLY-IF-CACHED").build(),
        )
        assertEquals(504, assertFailsWith<HttpException> { policy.checkNetworkRequest(request) }.response.code)
    }

    @Test
    fun cancellationIsNotConvertedIntoDeferredOrImageFailure() = runTest {
        assertFailsWith<CancellationException> {
            policy.intercept(TestChain(request()) { throw CancellationException("leaving screen") })
        }
    }

    @Test
    fun realFetcherDetachesImageSourceBeforeTransportClosesBodyWithoutDiskCache() = runTest {
        val bytes = ByteArray(20_003) { (it % 251).toByte() }
        val file = Files.createTempFile("nodyssey-image-body-", ".bin")
        try {
            Files.write(file, bytes)
            for (cachePolicy in listOf(CachePolicy.DISABLED, CachePolicy.READ_ONLY, CachePolicy.ENABLED)) {
                // A real file Source: close is not a no-op (unlike Buffer/ByteArrayInputStream).
                val raw = FileSystem.SYSTEM.source(file.toString().toPath())
                val body = NetworkResponseBody(raw.buffer())
                val client = object : NetworkClient {
                    override suspend fun <T> executeRequest(
                        request: NetworkRequest,
                        block: suspend (NetworkResponse) -> T,
                    ): T = try {
                        block(NetworkResponse(body = body))
                    } finally {
                        body.close()
                    }
                }
                val fetched = NetworkFetcher(
                    url = "https://example.invalid/image.png",
                    options = Options(context, diskCachePolicy = cachePolicy),
                    networkClient = lazyOf(client),
                    diskCache = lazyOf(null),
                    cacheStrategy = lazyOf(CacheStrategy.DEFAULT),
                    connectivityChecker = lazyOf(ConnectivityChecker.ONLINE),
                    concurrentRequestStrategy = lazyOf(ConcurrentRequestStrategy.UNCOORDINATED),
                ).fetch() as SourceFetchResult
                // This happens AFTER executeRequest returned and really closed the HTTP body.
                assertFails { raw.read(Buffer(), 1) }
                fetched.source.use { imageSource ->
                    assertContentEquals(bytes, imageSource.source().readByteArray())
                }
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private fun success(request: ImageRequest) = SuccessResult(ColorImage(), request)
    private fun ImageRequest.networkRequest() = NetworkRequest(data.toString(), extras = extras)

    private class TestChain(
        override val request: ImageRequest,
        override val size: Size = Size.ORIGINAL,
        val proceed: suspend (ImageRequest) -> ImageResult,
    ) : Interceptor.Chain {
        override fun withRequest(request: ImageRequest): Interceptor.Chain = TestChain(request, size, proceed)
        override fun withSize(size: Size): Interceptor.Chain = TestChain(request, size, proceed)
        override suspend fun proceed(): ImageResult = proceed(request)
    }
}
