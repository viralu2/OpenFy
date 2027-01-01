package org.openfy.app

import java.net.HttpURLConnection
import java.io.IOException

internal object NetworkAccess {
    private val connections = mutableSetOf<HttpURLConnection>()
    @Volatile var offline = false
        private set

    @Synchronized fun register(connection: HttpURLConnection) {
        if (offline) throw IOException("Offline")
        connections.add(connection)
    }

    @Synchronized fun release(connection: HttpURLConnection) {
        connections.remove(connection)
    }

    fun setOfflineMode(enabled: Boolean) {
        val pending = synchronized(this) {
            offline = enabled
            if (enabled) connections.toList() else emptyList()
        }
        pending.forEach { it.disconnect() }
    }
}
