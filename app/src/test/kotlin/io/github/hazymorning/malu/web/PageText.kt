package io.github.hazymorning.malu.web

internal fun Page.text(): String = html(load = 1, opening = false, runtime = "/_malu/runtime.js", base = "/_malu/base.css")
