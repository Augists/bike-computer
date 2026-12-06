package com.augists.bikecomputer.core.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.augists.bikecomputer.core.data.RideDao
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 数据备份：把所有骑行导出成 zip（每条 GPX + 一张汇总 CSV）。
 *
 * 数据只存在本机，所以"能不能自己留个底"是底线功能：
 * 换手机、清数据、App 出问题时，这个 zip 就是全部家当。
 */
object BackupExporter {

    data class Result(val file: File, val rideCount: Int, val pointCount: Int)

    /**
     * 生成备份包。GPX 用现有的 [GpxWriter]，CSV 用 [RideCsv]。
     *
     * @return 缓存目录里的 zip 文件；没有记录时返回 rideCount = 0 的空包
     */
    suspend fun build(context: Context, dao: RideDao): Result {
        val rides = dao.getFinishedRides()
        val rows = ArrayList<RideCsv.Row>(rides.size)
        var totalPoints = 0

        val timestamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val dir = File(context.cacheDir, "backup")
        if (!dir.exists()) dir.mkdirs()
        GpxExport.pruneOldFiles(dir, keepLatest = 3)
        val zipFile = File(dir, "bikecomputer-$timestamp.zip")

        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            for (ride in rides) {
                val points = dao.getPoints(ride.id)
                totalPoints += points.size
                rows += RideCsv.Row(ride, points.size)
                val name = ride.name.ifEmpty { "ride_${ride.startedAtMs}" }
                val safeName = name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                val entryName = "gpx/$safeName-${ride.id.take(6)}.gpx"
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(GpxWriter.build(ride, points, name).toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("rides.csv"))
            // Excel 打开 UTF-8 CSV 需要 BOM，否则中文变乱码
            zip.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            zip.write(RideCsv.build(rows).toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("README.txt"))
            zip.write(
                """
                自行车码表备份
                ==============
                导出时间：$timestamp
                骑行记录：${rides.size} 条
                轨迹点数：$totalPoints 个

                gpx/ 目录：每条骑行一个 GPX，Strava / RideWithGPS / 高德等都能直接导入
                rides.csv：全部骑行的汇总表（Excel 可直接打开）

                本文件由 app 在本地生成，不含任何账号或网络信息。
                """.trimIndent().toByteArray(),
            )
            zip.closeEntry()
        }

        return Result(zipFile, rides.size, totalPoints)
    }

    fun share(context: Context, file: File): kotlin.Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "导出备份").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
