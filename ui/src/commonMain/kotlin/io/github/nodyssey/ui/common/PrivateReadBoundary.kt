package io.github.nodyssey.ui.common

import io.github.plaza.core.net.SiteError

/** An explicit access refusal must not be drawn as a merely stale private inbox. No credential handling here. */
internal fun SiteError?.withholdsPrivateHistory(): Boolean = when (this) {
    SiteError.LoginRequired, SiteError.SessionUnrecognised, SiteError.PrivatePost, is SiteError.LevelRequired, is SiteError.Cloudflare -> true
    is SiteError.Http -> statusCode in setOf(401, 403, 404, 410)
    else -> false
}
