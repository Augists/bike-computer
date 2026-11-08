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
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        val rawName = ride.name.ifEmpty { "ride_${ride.startedAtMs}" }
        val safeName = rawName.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
        val file = File(dir, "$safeName.gpx")
        file.writeText(GpxWriter.build(ride, points, rawName))
        return file
    }

    fun share(context: Context, file: File) {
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
}
