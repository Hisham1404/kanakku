package io.github.hisham1404.kanakku.data.db

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/** One setting, such as a limit or a switch, as text. Deleting the row means "not set". */
@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

/** Reads and writes settings. */
@Dao
interface SettingsDao {
    /** The setting's value as it changes, or null while it is not set. */
    @Query("SELECT `value` FROM settings WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    /** The setting's value now, or null when it is not set. */
    @Query("SELECT `value` FROM settings WHERE `key` = :key")
    suspend fun get(key: String): String?

    /** Saves the setting, replacing any earlier value. */
    @Upsert
    suspend fun put(setting: SettingEntity)

    /** Removes the setting, so it reads as not set. */
    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun remove(key: String)
}
