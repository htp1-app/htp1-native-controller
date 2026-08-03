package app.htp1.shared.transport

import kotlinx.coroutines.flow.Flow

/**
 * One way of reaching an HTP-1. The MVP ships a LAN WebSocket implementation;
 * the interface is the seam where an RTC transport could slot in later
 * (remote-access opt-in / hardened-firmware future) without touching the
 * protocol client or UI.
 */
interface Transport {
    /**
     * Opens a fresh connection to the device at [host] (IP or hostname,
     * optionally `host:port`). Throws [TransportException] on failure.
     */
    suspend fun open(host: String): TransportConnection
}

/** A single live connection. One instance per connection attempt. */
interface TransportConnection {
    /**
     * Incoming text frames. The flow COMPLETES (normally) when the connection
     * closes for any reason — connection loss is a completion, not an error,
     * so collectors can treat "flow ended" uniformly as "reconnect now".
     */
    val incoming: Flow<String>

    /** Sends one text frame. Throws [TransportException] if the connection is gone. */
    suspend fun send(text: String)

    suspend fun close()
}

class TransportException(message: String, cause: Throwable? = null) : Exception(message, cause)
