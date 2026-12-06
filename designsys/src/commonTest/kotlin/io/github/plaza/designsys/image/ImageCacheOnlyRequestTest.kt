package io.github.plaza.designsys.image

import coil3.network.HttpException
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ImageCacheOnlyRequestTest {
    private val policy = WifiOnlyImagePolicy(flowOf(false)) { true }

    @Test
    fun onlyIfCachedInAnyHeaderValueVetoesNetworkWithoutTheWifiPreference() {
        val headers = NetworkHeaders.Builder()
            .add("Cache-Control", "max-age=0")
            .add("Cache-Control", "  ONLY-IF-CACHED , no-cache")
            .build()
        val failure = assertFailsWith<HttpException> {
            policy.checkNetworkRequest(NetworkRequest("https://example.invalid/image", headers = headers))
        }
        assertEquals(504, failure.response.code)
    }

    @Test
    fun unrelatedCacheDirectivesAndConditionalRequestsMayUseNetwork() {
        val headers = NetworkHeaders.Builder()
            .add("Cache-Control", "max-age=0, no-cache")
            .add("If-None-Match", "\"example-etag\"")
            .build()
        policy.checkNetworkRequest(NetworkRequest("https://example.invalid/image", headers = headers))
    }
}
