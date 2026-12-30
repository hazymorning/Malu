package io.github.hazymorning.malu

import android.app.Application
import android.content.Context

class MaluApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
io.github.hazymorning.malu.StartLog.mark("app")
        Migration.run(this)
        graph = AppGraph(this).also { it.load() }
io.github.hazymorning.malu.StartLog.mark("graph")
    }
}

val Context.graph: AppGraph get() = (applicationContext as MaluApp).graph
