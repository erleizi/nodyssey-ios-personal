package io.github.nodyssey.ui.login

/** Keeps the supplied document contained without blocking Turnstile's child frames. */
internal class TurnstileNavigationPolicy {
    private var mainFrameLoaded = false

    fun allows(isMainFrame: Boolean?, scheme: String?, host: String?, absoluteUrl: String?): Boolean {
        // A missing target frame is a new-window request, not the initial document.
        if (isMainFrame == null) return false
        if (isMainFrame) {
            if (mainFrameLoaded) return false
            mainFrameLoaded = true
            return true
        }
        // Child-frame navigation must not consume the one permitted main-frame load.
        return when {
            scheme.equals("https", ignoreCase = true) ->
                host.equals("challenges.cloudflare.com", ignoreCase = true)

            scheme.equals("about", ignoreCase = true) ->
                absoluteUrl.equals("about:blank", ignoreCase = true) ||
                    absoluteUrl.equals("about:srcdoc", ignoreCase = true)

            else -> false
        }
    }
}
