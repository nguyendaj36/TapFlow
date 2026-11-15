package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AutomationDao {
    @Transaction
    @Query("SELECT * FROM automation_profiles ORDER BY updatedAt DESC")
    fun observeAllProfiles(): Flow<List<AutomationProfileWithSteps>>

    @Transaction
    @Query("SELECT * FROM automation_profiles WHERE id = :profileId LIMIT 1")
    fun observeProfile(profileId: Long): Flow<AutomationProfileWithSteps?>

    @Transaction
    @Query("SELECT * FROM automation_profiles WHERE id = :profileId LIMIT 1")
    suspend fun getProfileOnce(profileId: Long): AutomationProfileWithSteps?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: AutomationProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: AutomationProfileEntity)

    @Query("DELETE FROM automation_profiles WHERE id = :profileId")
    suspend fun deleteProfileById(profileId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSteps(steps: List<AutomationStepEntity>)

    @Query("DELETE FROM automation_steps WHERE profileId = :profileId")
    suspend fun deleteStepsForProfile(profileId: Long)

    @Transaction
    suspend fun saveProfileWithSteps(
        profile: AutomationProfileEntity,
        steps: List<AutomationStepEntity>,
    ): Long {
        val updatedProfile = profile.copy(updatedAt = System.currentTimeMillis())
        val profileId = if (updatedProfile.id == 0L) {
            insertProfile(updatedProfile)
        } else {
            updateProfile(updatedProfile)
            updatedProfile.id
        }
        deleteStepsForProfile(profileId)
        val normalizedSteps = steps.mapIndexed { index, step ->
            step.copy(
                id = 0L,
                profileId = profileId,
                orderIndex = index,
            )
        }
        if (normalizedSteps.isNotEmpty()) {
            insertSteps(normalizedSteps)
        }
        return profileId
    }
}
