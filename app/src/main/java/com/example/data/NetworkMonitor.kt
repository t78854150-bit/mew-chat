package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NetworkMonitor {
    @Volatile
    private var registered = false

    private val _isOnline = MutableStateFlow(true)

    fun observeIsOnline(context: Context): StateFlow<Boolean> {
        ensureRegistered(context.applicationContext)
        return _isOnline.asStateFlow()
    }

    fun isOnlineNow(context: Context): Boolean {
        val appCtx = context.applicationContext
        val online = computeIsOnline(appCtx)
        _isOnline.value = online
        ensureRegistered(appCtx)
        return online
    }

    @Synchronized
    private fun ensureRegistered(appCtx: Context) {
        if (registered) return
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        _isOnline.value = computeIsOnline(appCtx)
        runCatching {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _isOnline.value = computeIsOnline(appCtx)
                }

                override fun onLost(network: Network) {
                    _isOnline.value = computeIsOnline(appCtx)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    _isOnline.value = computeIsOnline(appCtx)
                }

                override fun onUnavailable() {
                    _isOnline.value = false
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            registered = true
        }.onFailure {
            runCatching {
                cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        _isOnline.value = true
                    }

                    override fun onLost(network: Network) {
                        _isOnline.value = computeIsOnline(appCtx)
                    }
                })
                registered = true
            }
        }
    }

    private fun computeIsOnline(appCtx: Context): Boolean {
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return runCatching {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            hasInternet && validated
        }.getOrDefault(true)
    }
}
