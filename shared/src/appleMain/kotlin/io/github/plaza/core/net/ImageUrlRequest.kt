package io.github.plaza.core.net

import okio.IOException
import platform.Foundation.NSData
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.addValue
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod

/** Builds the image client's request without dropping conditional or repeated header values. */
fun imageUrlRequest(
    url: String,
    method: String,
    headers: List<Pair<String, String>>,
    body: NSData? = null,
): NSURLRequest {
    val target = NSURL.URLWithString(url) ?: throw IOException("Invalid image URL")
    return NSMutableURLRequest(uRL = target).apply {
        setHTTPMethod(method)
        headers.forEach { (name, value) -> addValue(value, forHTTPHeaderField = name) }
        body?.let { setHTTPBody(it) }
    }
}
