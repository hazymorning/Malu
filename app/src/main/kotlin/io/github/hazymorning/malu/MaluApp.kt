package io.github.hazymorning.malu

import android.app.Application
import android.content.Context

class MaluApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        Migration.run(this)
        graph = AppGraph(this).also { it.load() }
    }
}

val Context.graph: AppGraph get() = (applicationContext as MaluApp).graph
