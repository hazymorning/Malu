package io.github.hazymorning.malu

import android.app.Application
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.data.TokenStore
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import java.io.File

internal fun signedIn(app: Application, fetched: Catalog? = null): AppGraph {
    val folder = File(app.noBackupFilesDir, LegacyData.OWN).apply { mkdirs() }
    File(folder, ServerStore.FILE).writeText("""{"url":"https://home.invalid","name":"Zuhause"}""")
    File(folder, TokenStore.FILE).writeText("no login a server knows")
    File(folder, "settings.json").writeText("""{"examplesCreated":true}""")
    if (fetched != null) File(folder, "catalog.json").writeText(HaJson.encodeToString(Catalog.serializer(), fetched))
    return AppGraph(app).also {
        it.load()
        waitUntil("the app to be ready") { it.ready.value }
    }
}

internal fun AppGraph.end() {
    scope.cancel()
    waitUntil("the end of the app") { scope.coroutineContext.job.isCompleted }
}
