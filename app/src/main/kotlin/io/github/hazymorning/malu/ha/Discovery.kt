package io.github.hazymorning.malu.ha

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor

class Discovery(context: Context) {
    data class Found(val key: String, val name: String, val url: String)

    private val nsd = context.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<NsdServiceInfo>()
    private val watches = if (nsd != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Watches(nsd) else null
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null

    val found: StateFlow<List<Found>>
        field = MutableStateFlow(emptyList())
    val failed: StateFlow<Boolean>
        field = MutableStateFlow(false)

    fun start() {
        if (listener != null || nsd == null) {
            if (nsd == null) failed.value = true
            return
        }
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                failed.value = true
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                main.post { resolve(serviceInfo) }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                main.post { found.update { list -> list.filterNot { it.key == serviceInfo.serviceName } } }
            }
        }
        listener = discovery
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery)
        } catch (e: RuntimeException) {
            listener = null
            failed.value = true
        }
    }

    fun stop() {
        val discovery = listener ?: return
        listener = null
        try {
            nsd?.stopServiceDiscovery(discovery)
        } catch (e: IllegalArgumentException) {
            // Android had stopped it already.
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) watches?.clear()
        queue.clear()
    }

    private fun resolve(info: NsdServiceInfo) {
        if (listener == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && watches != null) {
            watches.watch(info)
        } else {
            queue.add(info)
            resolveNext()
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving || listener == null) return
        val next = queue.removeFirstOrNull() ?: return
        resolving = true
        nsd?.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                main.post {
                    resolving = false
                    resolveNext()
                }
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                main.post {
                    add(serviceInfo, listOfNotNull(serviceInfo.host))
                    resolving = false
                    resolveNext()
                }
            }
        })
    }

    private fun add(info: NsdServiceInfo, hosts: List<InetAddress>) {
        val attributes = info.attributes.mapValues { (_, value) -> value?.decodeToString() }
        val name = attributes["location_name"]?.takeIf { it.isNotBlank() } ?: info.serviceName
        val advertised = (attributes["internal_url"] ?: attributes["base_url"])?.toHttpUrlOrNull()
        val ipv4 = hosts.firstOrNull { it is Inet4Address }?.hostAddress
        val url = when {
            advertised?.isHttps == true -> advertised.toString()
            ipv4 != null && info.port > 0 -> "http://$ipv4:${info.port}/"
            advertised != null -> advertised.toString()
            else -> return
        }
        found.update { list ->
            // Anyone may announce the same name: one that leads elsewhere gets its own row instead of taking this one.
            (list.filterNot { it.key == info.serviceName && it.url == url } + Found(info.serviceName, name, url))
                .sortedBy { it.name.lowercase() }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private inner class Watches(private val nsd: NsdManager) {
        private val executor = Executor { main.post(it) }
        private val callbacks = mutableListOf<NsdManager.ServiceInfoCallback>()

        fun watch(info: NsdServiceInfo) {
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) = add(serviceInfo, serviceInfo.hostAddresses)
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            try {
                nsd.registerServiceInfoCallback(info, executor, callback)
                callbacks += callback
            } catch (e: RuntimeException) {
                // A service Android cannot follow is left out.
            }
        }

        fun clear() {
            callbacks.forEach {
                try {
                    nsd.unregisterServiceInfoCallback(it)
                } catch (e: IllegalArgumentException) {
                    // Android had dropped it already.
                }
            }
            callbacks.clear()
        }
    }

    private companion object {
        const val SERVICE_TYPE = "_home-assistant._tcp"
    }
}
