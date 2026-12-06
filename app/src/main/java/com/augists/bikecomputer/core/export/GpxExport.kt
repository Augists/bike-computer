package com.augists.bikecomputer.core.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import java.io.File

/** 把 GPX 写到缓存目录并通过系统分享出去，不申请存储权限。 */
object GpxExport {

    fun buildFile(context: Context, ride: RideEntity, points: List<TrackPointEntity>): File {
        val rawName = ride.name.ifEmpty { "ride_${ride.startedAtMs}" }
        val file = newExportFile(context, rawName, ".gpx")
        file.writeText(GpxWriter.build(ride, points, rawName))
        return file
    }

    fun share(context: Context, file: File): Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "导出 GPX").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    internal fun pruneOldFiles(dir: File, keepLatest: Int) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            if (files.size <= keepLatest) return
            files.sortedByDescending { it.lastModified() }
                .drop(keepLatest)
                .forEach { it.delete() }
        }
    }

    internal fun newExportFile(context: Context, name: String, suffix: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        pruneOldFiles(dir, keepLatest = 8)
        val prefix = name.replace(Regex("[\\\\/:*?\"<>|\\s\\p{Cntrl}]+"), "_")
            .take(48)
            .trimStart('.')
            .ifBlank { "ride" }
        return File.createTempFile("ride-$prefix-", suffix, dir)
    }
}
