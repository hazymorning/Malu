package io.github.hazymorning.malu.appupdate

import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.PackageManager.CERT_INPUT_RAW_X509
import androidx.annotation.StringRes
import io.github.hazymorning.malu.BuildConfig
import io.github.hazymorning.malu.R
import java.io.File
import java.io.IOException

class ApkInstaller(private val app: Context) {
    /** Why [apk] cannot update this app, or null. Android takes only a later build with the same name and key. */
    @StringRes
    fun refusal(apk: File): Int? {
        val pm = app.packageManager
        // Android 10 to 12 read an archive's signers only with GET_SIGNATURES.
        @Suppress("DEPRECATION")
        val info = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES)
        val signers = info?.signingInfo?.run { if (hasMultipleSigners()) apkContentsSigners else signingCertificateHistory }
        val ours = info?.packageName == app.packageName &&
            signers.orEmpty().any { pm.hasSigningCertificate(app.packageName, it.toByteArray(), CERT_INPUT_RAW_X509) }
        return when {
            info == null || !ours -> R.string.update_not_ours
            info.longVersionCode <= BuildConfig.VERSION_CODE -> R.string.update_not_newer
            else -> null
        }
    }

    fun install(apk: File, version: String) {
        val installer = app.packageManager.packageInstaller
        installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(app.packageName)
                setSize(apk.length())
                setInstallReason(PackageManager.INSTALL_REASON_USER)
            }
        val id =
            try {
                installer.createSession(params)
            } catch (e: SecurityException) {
                throw IOException("Android refused an install session", e)
            }
        try {
            installer.openSession(id).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite(apk.name, 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                session.commit(UpdateResultReceiver.pending(app, id, version).intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        } catch (e: RuntimeException) {
            installer.abandonSession(id)
            throw IOException("Android refused the install session", e)
        }
    }
}
