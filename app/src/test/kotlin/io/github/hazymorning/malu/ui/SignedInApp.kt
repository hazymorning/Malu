package io.github.hazymorning.malu.ui

import android.app.Application
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.data.TokenStore
import io.github.hazymorning.malu.ha.HaJson
import java.io.File

/**
 * The app as it starts for someone who signed in and chose a dashboard before, at an address nobody answers at, with
 * what it fetched from the home last, if anything.
 */
internal fun signedIn(app: Application, fetched: Catalog? = null): AppGraph {
    val folder = File(app.noBackupFilesDir, LegacyData.OWN).apply { mkdirs() }
    File(folder, ServerStore.FILE).writeText("""{"url":"https://home.invalid","name":"Zuhause"}""")
    File(folder, TokenStore.FILE).writeText("no login a server knows")
    File(folder, "settings.json").writeText("""{"examplesCreated":true}""")
    if (fetched != null) File(folder, "catalog.json").writeText(HaJson.encodeToString(Catalog.serializer(), fetched))
    return AppGraph(app).also { it.load() }
}
