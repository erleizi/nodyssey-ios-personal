package io.github.plaza.core.net

import io.github.plaza.core.toByteArray
import io.github.plaza.core.toNSData
import kotlinx.coroutines.CancellationException
import okio.IOException
import platform.Foundation.HTTPMethod
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.valueForHTTPHeaderField
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ImageHttpTransportTest {
    private val url = "https://example.invalid/image.png"
    private fun response(code: Long) = NSHTTPURLResponse(
        uRL = NSURL.URLWithString(url)!!,
        statusCode = code,
        HTTPVersion = "HTTP/1.1",
        headerFields = mapOf<Any?, Any?>("ETag" to "\"new-etag\"", "Cache-Control" to "max-age=60"),
    )

    @Test
    fun methodAndConditionalHeadersReachTheActualFoundationRequest() {
        val request = imageUrlRequest(
            url = url,
            method = "HEAD",
            headers = listOf(
                "If-None-Match" to "\"old-etag\"",
                "If-Modified-Since" to "Wed, 21 Oct 2015 07:28:00 GMT",
                "Accept" to "image/png",
                "Accept" to "image/svg+xml",
            ),
        )
        assertEquals("HEAD", request.HTTPMethod)
        assertEquals("\"old-etag\"", request.valueForHTTPHeaderField("If-None-Match"))
        assertEquals("Wed, 21 Oct 2015 07:28:00 GMT", request.valueForHTTPHeaderField("If-Modified-Since"))
        assertEquals("image/png,image/svg+xml", request.valueForHTTPHeaderField("Accept")?.replace(" ", ""))
    }

    @Test
    fun notModifiedAndNoContentWithoutNSDataRemainRealHttpResponses() {
        for (code in listOf(304L, 204L)) {
            val result = urlSessionBytesResult(null, response(code), null)
            assertEquals(code.toInt(), result.statusCode)
            assertEquals(0uL, result.data.length)
            assertEquals("\"new-etag\"", result.headers.first { it.first.equals("ETag", true) }.second)
        }
    }

    @Test
    fun forbiddenResponseKeepsItsStatusHeadersAndBodyInsteadOfBecoming599Or200() {
        val bytes = "hotlink refused".encodeToByteArray()
        val result = urlSessionBytesResult(bytes.toNSData(), response(403), null)
        assertEquals(403, result.statusCode)
        assertContentEquals(bytes, result.data.toByteArray())
        assertEquals("max-age=60", result.headers.first { it.first.equals("Cache-Control", true) }.second)
    }

    @Test
    fun nativeCancellationIsNotTurnedIntoAnHttpFailure() {
        val error = NSError(domain = NSURLErrorDomain, code = NSURLErrorCancelled, userInfo = null)
        assertFailsWith<CancellationException> { urlSessionBytesResult(null, null, error) }
    }

    @Test
    fun transportFailureAndMissingResponseThrowRatherThanInventingAStatusCode() {
        val error = NSError(domain = NSURLErrorDomain, code = -1009, userInfo = null)
        assertFailsWith<IOException> { urlSessionBytesResult(null, null, error) }
        assertFailsWith<IOException> { urlSessionBytesResult(null, null, null) }
    }
}
