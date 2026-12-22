package com.augists.bikecomputer.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class TrackThumbnailPoint(val lat: Double, val lon: Double, val startsSegment: Boolean)

@Dao
interface RideDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRide(ride: RideEntity)

    @Update
    suspend fun updateRide(ride: RideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<TrackPointEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLaps(laps: List<LapEntity>)

    @Query("SELECT * FROM rides ORDER BY startedAtMs DESC")
    fun observeRides(): Flow<List<RideEntity>>

    // 与历史缩略图一致，至少两个定位点才能画出轨迹。利用 (rideId, seq) 索引只查第二个点。
    @Query("""
        SELECT * FROM rides WHERE finished = 1 AND EXISTS (
            SELECT 1 FROM track_points WHERE rideId = rides.id LIMIT 1 OFFSET 1
        ) ORDER BY startedAtMs DESC
    """)
    fun observeTrackedRides(): Flow<List<RideEntity>>

    /** 备份导出用：一次性取全部已结束的骑行 */
    @Query("SELECT * FROM rides WHERE finished = 1 ORDER BY startedAtMs DESC")
    suspend fun getFinishedRides(): List<RideEntity>

    /** 首页"上次骑行"卡片：只取最近一条已结束、且真的骑出去过的记录。 */
    @Query("SELECT * FROM rides WHERE finished = 1 AND distanceM >= 10.0 ORDER BY startedAtMs DESC LIMIT 1")
    fun observeLastRide(): Flow<RideEntity?>

    @Query("SELECT * FROM rides WHERE id = :id")
    fun observeRide(id: String): Flow<RideEntity?>

    @Query("SELECT * FROM rides WHERE id = :id")
    suspend fun getRide(id: String): RideEntity?

    @Query("SELECT * FROM track_points WHERE rideId = :id ORDER BY seq ASC")
    suspend fun getPoints(id: String): List<TrackPointEntity>

    @Query(
        """
        SELECT p.lat, p.lon, p.startsSegment
        FROM track_points p
        CROSS JOIN (
            SELECT MIN(seq) AS firstSeq, MAX(seq) AS lastSeq FROM track_points WHERE rideId = :id
        ) bounds
        WHERE p.rideId = :id AND (
            p.seq = bounds.lastSeq OR p.startsSegment = 1 OR
            (p.seq - bounds.firstSeq) % MAX(1, (bounds.lastSeq - bounds.firstSeq + 46) / 47) = 0
        )
        ORDER BY p.seq
        """,
    )
    suspend fun getTrackThumbnail(id: String): List<TrackThumbnailPoint>

    @Query("SELECT * FROM track_points WHERE rideId = :id ORDER BY seq ASC")
    fun observePoints(id: String): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM laps WHERE rideId = :id ORDER BY lapIndex ASC")
    suspend fun getLaps(id: String): List<LapEntity>

    @Query("SELECT * FROM laps WHERE rideId = :id ORDER BY lapIndex ASC")
    fun observeLaps(id: String): Flow<List<LapEntity>>

    /** 上次异常结束、还没写结束时间的骑行，用于启动时恢复。 */
    @Query("SELECT * FROM rides WHERE finished = 0 AND endedAtMs = 0 ORDER BY startedAtMs DESC")
    suspend fun danglingRides(): List<RideEntity>

    @Query("DELETE FROM track_points WHERE rideId = :id")
    suspend fun deletePoints(id: String)

    @Query("DELETE FROM laps WHERE rideId = :id")
    suspend fun deleteLaps(id: String)

    @Query("DELETE FROM rides WHERE id = :id")
    suspend fun deleteRide(id: String)

    @Query("SELECT COUNT(*) FROM track_points WHERE rideId = :id")
    suspend fun pointCount(id: String): Int

    // ── 路线 ────────────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoute(route: RouteEntity)

    @Query("SELECT * FROM routes ORDER BY createdAtMs DESC")
    fun observeRoutes(): Flow<List<RouteEntity>>

    @Query("SELECT * FROM routes WHERE id = :id")
    suspend fun getRoute(id: String): RouteEntity?

    @Query("SELECT * FROM routes WHERE active = 1 LIMIT 1")
    suspend fun activeRoute(): RouteEntity?

    @Query("UPDATE routes SET active = 0")
    suspend fun clearActiveRoute()

    @Query("UPDATE routes SET active = (id = :id) WHERE (active = 1 OR id = :id) AND EXISTS (SELECT 1 FROM routes WHERE id = :id)")
    suspend fun setActiveRoute(id: String)

    @Query("UPDATE routes SET name = :name WHERE id = :id")
    suspend fun renameRoute(id: String, name: String): Int

    @Query("DELETE FROM routes WHERE id = :id")
    suspend fun deleteRoute(id: String)

    // ── 统计聚合 ────────────────────────────────────────────────────────

    @Query("SELECT COUNT(*) FROM rides WHERE finished = 1 AND startedAtMs >= :since")
    fun observeRideCountSince(since: Long): Flow<Int>

    @Query("SELECT COALESCE(SUM(distanceM), 0) FROM rides WHERE finished = 1 AND startedAtMs >= :since")
    fun observeDistanceSince(since: Long): Flow<Double>

    @Query("SELECT COALESCE(SUM(movingMs), 0) FROM rides WHERE finished = 1 AND startedAtMs >= :since")
    fun observeMovingMsSince(since: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(ascentM), 0) FROM rides WHERE finished = 1 AND startedAtMs >= :since")
    fun observeAscentSince(since: Long): Flow<Double>

    @Query("SELECT COALESCE(MAX(distanceM), 0) FROM rides WHERE finished = 1")
    fun observeBestDistance(): Flow<Double>

    @Query("SELECT COALESCE(MAX(ascentM), 0) FROM rides WHERE finished = 1")
    fun observeBestAscent(): Flow<Double>

    /** 最快均速只在 5 km 以上的骑行里比，避免短距离冲刺刷榜 */
    @Query("SELECT COALESCE(MAX(avgMovingSpeedMps), 0) FROM rides WHERE finished = 1 AND distanceM >= 5000")
    fun observeBestAvgSpeed(): Flow<Double>
}
