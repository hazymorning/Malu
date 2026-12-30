package io.github.hazymorning.malu

import android.content.Context
import io.github.hazymorning.malu.data.FormerName
import io.github.hazymorning.malu.data.JsonFile
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.LocalAddress
import kotlinx.serialization.builtins.serializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

/** Brings what an older install left up to the current version, once; the version done is kept with the app's files. */
object Migration {
    private const val VERSION = 2
    private const val FILE = "version.json"
    private const val LEGACY_REMOVED = ".legacy-removed"
    private val FORMER_MARKS = listOf(LEGACY_REMOVED, ".homes-forgotten", ".login-pending", ".storage-pending")

    fun run(context: Context) {
        val local = File(context.noBackupFilesDir, LegacyData.OWN)
        val version = JsonFile(File(local, FILE), Int.serializer())
        val done = version.read() ?: 0
        if (done >= VERSION) return
        if (done < 1) {
            FormerName.moveIn(context.filesDir, context.noBackupFilesDir, context.cacheDir)
            if (!File(local, LEGACY_REMOVED).exists()) LegacyData.clear(context)
            checkNamedAddresses(local)
        }
        // The app kept pictures of the dashboard there, to start with.
        File(local, "start").deleteRecursively()
        if (version.tryWrite(VERSION)) FORMER_MARKS.forEach { File(local, it).delete() }
    }

    /**
     * The addresses a server names are checked as they are stored, as plain http needs a local one. Those stored
     * unchecked go unless their name is local; the server names them again over the next trusted connection.
     */
    internal fun checkNamedAddresses(local: File) {
        val file = JsonFile(File(local, ServerStore.FILE), Server.serializer())
        val server = file.read()?.takeUnless { it.addressesSet } ?: return
        fun checked(address: String?) = address?.takeIf { text ->
            text.toHttpUrlOrNull()?.let { it.isHttps || LocalAddress.isLocalName(it.host) } == true
        }
        val kept = server.copy(internalUrl = checked(server.internalUrl), externalUrl = checked(server.externalUrl))
        if (kept != server) file.tryWrite(kept)
    }
}
