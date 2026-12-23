package com.augists.bikecomputer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.data.RideTransfer
import java.security.MessageDigest
import kotlin.concurrent.thread

/** Debug only. A package name alone does not authenticate the recipient. */
class DebugTransferProvider : ContentProvider() {
    override fun onCreate() = true

    @Suppress("DEPRECATION")
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val app = requireNotNull(context)
        val pkg = "com.augists.bikecomputer"
        if (mode != "r" || uri.path != "/history" || callingPackage != pkg) throw SecurityException()
        val cert = app.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            .signatures?.singleOrNull() ?: throw SecurityException()
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(cert.toByteArray())
            .joinToString("") { "%02X".format(it) }
        if (fingerprint != "BEE874E3EA04B5B4123974AAFCF86FEEC44020B853E7A90858D041D68C204820") {
            throw SecurityException()
        }
        val (reader, writer) = ParcelFileDescriptor.createReliablePipe()
        thread(name = "history-transfer") {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writer).use {
                    RideTransfer.write(AppDatabase.get(app), it)
                }
            } catch (_: Exception) {
                // The receiver rejects incomplete streams and rolls back the transaction.
                writer.close()
            }
        }
        return reader
    }

    override fun getType(uri: Uri) = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
