package com.augists.bikecomputer.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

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

    @Query("SELECT * FROM rides WHERE id = :id")
    fun observeRide(id: String): Flow<RideEntity?>

    @Query("SELECT * FROM rides WHERE id = :id")
    suspend fun getRide(id: String): RideEntity?

    @Query("SELECT * FROM track_points WHERE rideId = :id ORDER BY seq ASC")
    suspend fun getPoints(id: String): List<TrackPointEntity>

    @Query("SELECT * FROM track_points WHERE rideId = :id ORDER BY seq ASC")
    fun observePoints(id: String): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM laps WHERE rideId = :id ORDER BY lapIndex ASC")
    suspend fun getLaps(id: String): List<LapEntity>

    @Query("SELECT * FROM laps WHERE rideId = :id ORDER BY lapIndex ASC")
    fun observeLaps(id: String): Flow<List<LapEntity>>

    /** 上次异常结束、还没写结束时间的骑行，用于启动时恢复。 */
    @Query("SELECT * FROM rides WHERE endedAtMs = 0 ORDER BY startedAtMs DESC")
    suspend fun danglingRides(): List<RideEntity>

    @Query("DELETE FROM track_points WHERE rideId = :id")
    suspend fun deletePoints(id: String)

    @Query("DELETE FROM laps WHERE rideId = :id")
    suspend fun deleteLaps(id: String)

    @Query("DELETE FROM rides WHERE id = :id")
    suspend fun deleteRide(id: String)

    @Query("SELECT COUNT(*) FROM track_points WHERE rideId = :id")
    suspend fun pointCount(id: String): Int
}
