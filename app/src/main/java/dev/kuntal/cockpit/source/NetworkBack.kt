package dev.kuntal.cockpit.source

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow

/** Android's word that a network is there (again): one Unit each time. The callback is taken back when the collector stops. */
internal object NetworkBack {
    fun of(ctx: Context): Flow<Unit> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return emptyFlow()
        return callbackFlow {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { trySend(Unit) }
            }
            val on = runCatching { cm.registerDefaultNetworkCallback(cb) }.isSuccess        // no permission or a broken service: nothing
            awaitClose { if (on) runCatching { cm.unregisterNetworkCallback(cb) } }
        }
    }
}
