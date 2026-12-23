package io.github.hazymorning.malu.util

import java.security.MessageDigest

fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this).toHexString()

fun String.sha256(): String = encodeToByteArray().sha256()
