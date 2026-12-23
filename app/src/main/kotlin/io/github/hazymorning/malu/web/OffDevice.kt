package io.github.hazymorning.malu.web

import okhttp3.OkHttpClient
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import javax.net.SocketFactory

/**
 * Sockets that never connect to the device itself. A picture's address may come from anyone, such as a cover that a
 * guest's phone casts, and neither it nor an address it redirects to may reach the services on the device.
 */
internal object OffDeviceSocketFactory : SocketFactory() {
    override fun createSocket(): Socket = Guarded()

    override fun createSocket(host: String, port: Int): Socket = Guarded().apply { connect(InetSocketAddress(host, port)) }

    override fun createSocket(host: String, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        Guarded().apply {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port))
        }

    override fun createSocket(host: InetAddress, port: Int): Socket = Guarded().apply { connect(InetSocketAddress(host, port)) }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        Guarded().apply {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port))
        }

    private class Guarded : Socket() {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val address = (endpoint as? InetSocketAddress)?.address
            if (address == null || isOnDevice(address)) throw ConnectException("On the device: $endpoint")
            super.connect(endpoint, timeout)
        }
    }
}

/** Without a proxy, as that could be on the device. */
internal fun offDeviceClient(base: OkHttpClient): OkHttpClient =
    base.newBuilder().proxy(Proxy.NO_PROXY).socketFactory(OffDeviceSocketFactory).build()

internal fun isOnDevice(address: InetAddress, own: (InetAddress) -> Boolean = ::ownAddress): Boolean =
    address.isLoopbackAddress || address.isAnyLocalAddress || address.isLinkLocalAddress || address.isMulticastAddress ||
        own(address)

private fun ownAddress(address: InetAddress): Boolean =
    try {
        NetworkInterface.getByInetAddress(address) != null
    } catch (e: SocketException) {
        true
    }
