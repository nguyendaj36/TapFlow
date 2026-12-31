package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class AutomationTypeConverters {
    @TypeConverter
    fun fromActionType(value: ActionType): String = value.name

    @TypeConverter
    fun toActionType(value: String): ActionType =
        ActionType.entries.firstOrNull { it.name == value } ?: ActionType.TAP

    @TypeConverter
    fun fromProfileMode(value: ProfileMode): String = value.name

    @TypeConverter
    fun toProfileMode(value: String): ProfileMode =
        ProfileMode.entries.firstOrNull { it.name == value } ?: ProfileMode.MULTI_SEQUENCE

    @TypeConverter
    fun fromRepeatMode(value: RepeatMode): String = value.name

    @TypeConverter
    fun toRepeatMode(value: String): RepeatMode =
        RepeatMode.entries.firstOrNull { it.name == value } ?: RepeatMode.INFINITE
}

@Database(
    entities = [AutomationProfileEntity::class, AutomationStepEntity::class],
    version = 2,
    exportSchema = false,
)
@TypeConverters(AutomationTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun automationDao(): AutomationDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE automation_steps ADD COLUMN pathPoints TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tapflow_database",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
