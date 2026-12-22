package io.github.hazymorning.malu.ha

import okhttp3.HttpUrl
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Plain http goes only to addresses inside the home network; anything that leaves it needs https. A name counts as
 * local when it can only exist there, or when every address it resolves to is private.
 */
object LocalAddress {
    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain")
    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** Whether Malu may use [url]; this resolves names, so it belongs where an address is entered or stored. */
    fun allowed(url: HttpUrl): Boolean = url.isHttps || isLocalName(url.host) || resolvesPrivate(url.host)

    fun isLocalName(host: String): Boolean {
        val name = host.lowercase().trimEnd('.')
        if (name == "localhost" || LOCAL_SUFFIXES.any(name::endsWith)) return true
        if (!name.contains(':') && !IPV4.matches(name)) return !name.contains('.')
        return literal(name)?.let(::isPrivate) == true
    }

    fun literal(host: String): InetAddress? {
        val name = host.lowercase()
        return when {
            name.contains(':') -> runCatching { InetAddress.getByName(name) }.getOrNull()
            IPV4.matches(name) -> name.split('.').takeIf { parts -> parts.none { it.length > 1 && it.startsWith('0') } }
                ?.map(String::toInt)?.takeIf { parts -> parts.all { it <= 255 } }
                ?.let { parts -> InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() }) }
            else -> null
        }
    }

    private fun resolvesPrivate(host: String): Boolean {
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (e: UnknownHostException) {
            return false
        }
        return addresses.isNotEmpty() && addresses.all(::isPrivate)
    }

    fun isPrivate(address: InetAddress): Boolean = when {
        address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress -> true
        address is Inet4Address -> {
            val bytes = address.address
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            first == 100 && second in 64..127
        }
        address is Inet6Address -> (address.address[0].toInt() and 0xfe) == 0xfc
        else -> false
    }
}
