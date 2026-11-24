package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.SettingEntity
import io.github.hisham1404.kanakku.data.db.SettingsDao
import kotlinx.coroutines.flow.Flow

/** Settings as key and text pairs, stored in the encrypted database. */
class SettingsRepository(private val dao: SettingsDao) {
    /** The value for [key] as it changes, or null while it is not set. */
    fun observe(key: String): Flow<String?> = dao.observe(key)

    /** The value for [key] now, or null when it is not set. */
    suspend fun get(key: String): String? = dao.get(key)

    /** Saves [value] for [key], replacing any earlier value. */
    suspend fun put(key: String, value: String) = dao.put(SettingEntity(key, value))

    /** Removes the value for [key], so it reads as not set. */
    suspend fun remove(key: String) = dao.remove(key)
}
