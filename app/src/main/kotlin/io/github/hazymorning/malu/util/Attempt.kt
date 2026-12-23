package io.github.hazymorning.malu.util

import kotlinx.coroutines.CancellationException

/** Like runCatching for work that suspends: a cancellation is no failure of the work and goes on. */
inline fun <T> attempt(work: () -> T): Result<T> =
    runCatching(work).onFailure { if (it is CancellationException || it !is Exception) throw it }
