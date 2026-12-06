@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nodyssey.ios

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_constrained
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create

/**
 * Process-lifetime monitor, like the singleton ImageLoader it serves. Unlike a one-shot snapshot it
 * follows cellular -> Wi-Fi and offline -> online transitions, including after an unknown first path.
 * Unknown never authorizes a download; wait briefly for the initial callback without blocking cached
 * pictures indefinitely. A retry consults the latest path, and a manual load bypasses this entirely.
 */
internal object ImageNetworkMonitor {
    private val unmetered = MutableStateFlow<Boolean?>(null)
    private val monitor = nw_path_monitor_create()?.also { monitor ->
        nw_path_monitor_set_update_handler(monitor) { path ->
            unmetered.value = path != null &&
                nw_path_get_status(path) == nw_path_status_satisfied &&
                !nw_path_is_expensive(path) && !nw_path_is_constrained(path) &&
                (
                    nw_path_uses_interface_type(path, nw_interface_type_wifi) ||
                        nw_path_uses_interface_type(path, nw_interface_type_wired)
                    )
        }
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("io.github.nodyssey.images.path", null))
        nw_path_monitor_start(monitor)
    }

    suspend fun hasUnmeteredNetwork(): Boolean {
        if (monitor == null) return false
        return unmetered.value ?: (withTimeoutOrNull(1_000) { unmetered.filterNotNull().first() } ?: false)
    }
}
