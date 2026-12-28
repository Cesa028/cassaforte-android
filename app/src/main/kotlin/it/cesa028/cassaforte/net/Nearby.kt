package it.cesa028.cassaforte.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import java.net.Inet4Address

data class Device(val id: String, val name: String, val addresses: List<LanAddress>, val hasVault: Boolean)

/**
 * Annuncia questo telefono sulla rete locale (mDNS) e cerca gli altri dispositivi con «Trasferisci tra dispositivi» aperto.
 * L'annuncio contiene il nome del telefono, un identificativo casuale nuovo ogni volta e se c'è un archivio da inviare.
 */
class Nearby(context: Context, name: String, port: Int, hasVault: Boolean, private val changed: (List<Device>) -> Unit) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val id = Protocol.hex(it.cesa028.cassaforte.crypto.VaultFormat.randomBytes(8))
    private val lock = Any()
    private val found = linkedMapOf<String, Device>()
    private val waiting = ArrayDeque<Pair<NsdServiceInfo, Int>>()
    private var resolving = false
    @Volatile private var closed = false

    private val registration = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit      // resta la ricerca e l'indirizzo a mano
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            if (id in info.serviceName) return
            synchronized(lock) { waiting += info to 0 }
            resolveNext()
        }
        override fun onServiceLost(info: NsdServiceInfo) = publish { found.remove(info.serviceName) }
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
    }

    init {
        if (port != 0) runCatching {
            nsd.registerService(NsdServiceInfo().apply {
                serviceName = "Cassaforte-$id"; serviceType = TYPE; setPort(port)
                setAttribute("id", id); setAttribute("v", "1"); setAttribute("n", name); setAttribute("s", if (hasVault) "1" else "0")
            }, NsdManager.PROTOCOL_DNS_SD, registration)
        }
        runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discovery) }
    }

    private fun publish(change: () -> Unit) {
        val all = synchronized(lock) { change(); found.values.distinctBy { it.id }.sortedBy { it.name.lowercase() } }
        if (!closed) changed(all)
    }

    /** Android risolve un solo servizio per volta; se fallisce si riprova un paio di volte. */
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val (next, tries) = synchronized(lock) {
            if (resolving || closed) return
            (waiting.removeFirstOrNull() ?: return).also { resolving = true }
        }
        fun done() { synchronized(lock) { resolving = false }; resolveNext() }
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                if (tries < 2) synchronized(lock) { waiting += next to tries + 1 }
                done()
            }
            override fun onServiceResolved(info: NsdServiceInfo) {
                fun text(k: String) = info.attributes[k]?.toString(Charsets.UTF_8)
                val hosts = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                val addresses = hosts.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.filter(Protocol::isLan).map { LanAddress(it, info.port) }
                val peer = text("id")
                if (peer != null && peer != id && text("v") == "1" && addresses.isNotEmpty())
                    publish { found[next.serviceName] = Device(peer.take(64), Protocol.cleanName(text("n")), addresses, text("s") == "1") }
                done()
            }
        })
    }

    fun close() {
        closed = true
        runCatching { nsd.stopServiceDiscovery(discovery) }
        runCatching { nsd.unregisterService(registration) }
    }

    companion object {
        private const val TYPE = "_cassaforte._tcp"

        fun deviceName(context: Context): String =
            Protocol.cleanName(runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull() ?: Build.MODEL)
    }
}
