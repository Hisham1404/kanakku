package io.github.hisham1404.kanakku.data.db

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.driver.SQLCipherDriver

// A first, throwaway schema that proves Room 3, KSP and SQLCipher build together on this
// PC. It is replaced by the real version 1 schema before the app is ever installed, so it
// needs no migration (CLAUDE.md rule 10 applies from the first install on).

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

@Dao
interface AccountDao {
    @Insert
    suspend fun insert(account: AccountEntity): Long

    @Query("SELECT * FROM accounts ORDER BY name")
    fun observeAll(): Flow<List<AccountEntity>>
}

@Database(entities = [AccountEntity::class], version = 1)
abstract class KanakkuDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao

    companion object {
        fun open(context: Context, passphrase: ByteArray): KanakkuDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder<KanakkuDatabase>(context, context.getDatabasePath("kanakku.db").absolutePath)
                .setDriver(SQLCipherDriver(passphrase, null, null))
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
        }
    }
}
