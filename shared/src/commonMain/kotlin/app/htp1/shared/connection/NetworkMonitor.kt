package app.htp1.shared.connection

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Platform network availability. When availability flips to true the
 * connection engine re-dials immediately instead of waiting out its backoff.
 *
 * Implementations are injected by the host app (Android: ConnectivityManager
 * callback in `androidMain`; iOS: NWPathMonitor).
 * [Always] is a valid default — the engine still reconnects, just on backoff
 * pacing alone.
 */
interface NetworkMonitor {
    val available: Flow<Boolean>

    object Always : NetworkMonitor {
        override val available: Flow<Boolean> = MutableStateFlow(true)
    }
}
