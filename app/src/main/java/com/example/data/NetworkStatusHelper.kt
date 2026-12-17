package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import com.example.model.ConnectivityIssue

object NetworkStatusHelper {

    fun isAirplaneModeEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0
            ) != 0
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun hasPhysicalInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false

        fun NetworkCapabilities.hasUnderlyingTransport(): Boolean {
            val hasTransport = hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val hasNet = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            return hasTransport && hasNet
        }

        val activeCaps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        if (activeCaps != null && activeCaps.hasUnderlyingTransport()) {
            return true
        }

        return cm.allNetworks.any { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@any false
            caps.hasUnderlyingTransport()
        }
    }

    fun evaluateConnectivity(
        isAirplaneMode: Boolean,
        hasInternetTransport: Boolean
    ): ConnectivityIssue {
        return when {
            hasInternetTransport -> ConnectivityIssue.NONE
            isAirplaneMode -> ConnectivityIssue.AIRPLANE_MODE
            else -> ConnectivityIssue.NO_INTERNET
        }
    }

    fun checkConnectivity(context: Context): ConnectivityIssue {
        return evaluateConnectivity(
            isAirplaneMode = isAirplaneModeEnabled(context),
            hasInternetTransport = hasPhysicalInternet(context)
        )
    }
}