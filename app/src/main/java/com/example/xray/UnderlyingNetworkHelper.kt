package com.example.xray

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.ParcelFileDescriptor
import com.example.model.VpnConnectionState
import com.example.vpn.VpnStateHolder
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Tracks the device's physical (non-VPN) network so probe sockets can bypass
 * both this app's own VPN tunnel and any external VPN app.
 */
object UnderlyingNetworkHelper {

    private val callbackRegistered = AtomicBoolean(false)
    private val cachedPhysicalNetwork = AtomicReference<Network?>(null)

    fun ensureCallbackRegistered(context: Context) {
        if (!callbackRegistered.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            callbackRegistered.set(false)
            return
        }
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    cachedPhysicalNetwork.set(network)
                }

                override fun onLost(network: Network) {
                    cachedPhysicalNetwork.compareAndSet(network, null)
                }
            })
        }.onFailure {
            callbackRegistered.set(false)
        }
    }

    fun isOwnVpnActive(): Boolean {
        val state = VpnStateHolder.connectionState.value
        return state is VpnConnectionState.Connected ||
            state is VpnConnectionState.Connecting ||
            state is VpnConnectionState.KillSwitchActive
    }

    fun isAnyVpnActive(context: Context): Boolean {
        if (isOwnVpnActive()) return true
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return runCatching {
            val activeCaps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            if (activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return@runCatching true
            @Suppress("DEPRECATION")
            cm.allNetworks.any { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }

    fun findNonVpnNetwork(context: Context): Network? {
        ensureCallbackRegistered(context)
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null

        val cached = cachedPhysicalNetwork.get()
        if (cached != null) {
            val caps = runCatching { cm.getNetworkCapabilities(cached) }.getOrNull()
            if (caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                return cached
            } else {
                cachedPhysicalNetwork.compareAndSet(cached, null)
            }
        }

        val active = runCatching { cm.activeNetwork }.getOrNull()
        if (active != null) {
            val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull()
            if (caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                cachedPhysicalNetwork.set(active)
                return active
            }
        }

        return runCatching {
            @Suppress("DEPRECATION")
            val candidates = cm.allNetworks.mapNotNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@mapNotNull null
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
                val priority = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 0
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 1
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 2
                    else -> 3
                }
                val validatedBonus = if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 0 else 10
                Triple(priority + validatedBonus, net, caps)
            }
            candidates.minByOrNull { it.first }?.second?.also { cachedPhysicalNetwork.set(it) }
        }.getOrNull()
    }

    /**
     * Binds an arbitrary native socket fd (owned by Go/Xray) to the underlying
     * non-VPN network when a VPN is active. Uses a dup'd ParcelFileDescriptor
     * so Go keeps full ownership of the original fd.
     */
    fun bindFdToNonVpnNetwork(context: Context, fd: Int): Boolean {
        if (fd < 0) return true
        val net = findNonVpnNetwork(context) ?: return true
        return runCatching {
            ParcelFileDescriptor.fromFd(fd).use { dupPfd ->
                net.bindSocket(dupPfd.fileDescriptor)
            }
            true
        }.getOrDefault(true)
    }

    /**
     * Creates a TCP socket bound to the physical non-VPN network when a VPN
     * is active, or a normal socket otherwise.
     */
    fun createBypassSocket(context: Context, bypassVpn: Boolean): Socket {
        if (!bypassVpn) return Socket()
        val net = findNonVpnNetwork(context) ?: return Socket()
        return runCatching { net.socketFactory.createSocket() }.getOrElse { Socket() }
    }
}
