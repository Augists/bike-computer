package com.augists.bikecomputer.core.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.augists.bikecomputer.core.data.LapEntity
import com.augists.bikecomputer.core.data.RideEntity
import com.augists.bikecomputer.core.data.TrackPointEntity
import java.io.File

/** 把 TCX（含分段 Lap）写到缓存目录并通过系统分享出去，不申请存储权限。 */
object TcxExport {

    fun buildFile(
        context: Context,
        ride: RideEntity,
        points: List<TrackPointEntity>,
        laps: List<LapEntity>,
    ): File {
        val rawName = ride.name.ifEmpty { "ride_${ride.startedAtMs}" }
        val file = GpxExport.newExportFile(context, rawName, ".tcx")
        file.writeText(TcxWriter.build(ride, points, laps, rawName))
        return file
    }

    fun share(context: Context, file: File): Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.garmin.tcx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "导出 TCX").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
