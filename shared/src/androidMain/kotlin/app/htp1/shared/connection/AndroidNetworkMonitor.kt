package app.htp1.shared.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** ConnectivityManager-backed [NetworkMonitor]. */
class AndroidNetworkMonitor(context: Context) : NetworkMonitor {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    override val available: Flow<Boolean> = callbackFlow {
        // Track live networks as a set: onLost for a dying network can arrive
        // after onAvailable of its replacement, so a single boolean would
        // report offline while a healthy network exists.
        val live = mutableSetOf<Network>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                synchronized(live) { live.add(network) }
                trySend(true)
            }

            override fun onLost(network: Network) {
                val any = synchronized(live) { live.remove(network); live.isNotEmpty() }
                trySend(any || currentlyAvailable())
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager.registerNetworkCallback(request, callback)
        trySend(currentlyAvailable())
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }.conflate()

    private fun currentlyAvailable(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
