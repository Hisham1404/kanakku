package io.github.hisham1404.kanakku.data.db

import android.content.Context
import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import io.github.hisham1404.kanakku.data.crypto.DatabaseKeyStore
import io.github.hisham1404.kanakku.data.crypto.KeystoreWrappingKey
import io.github.hisham1404.kanakku.data.crypto.SqlCipherKey
import kotlinx.coroutines.Dispatchers
import net.zetetic.database.sqlcipher.driver.SQLCipherDriver
import java.io.File

/**
 * The app's database, encrypted with SQLCipher (CLAUDE.md rule 7).
 *
 * Version 1 is the first schema ever installed; the app had not been installed before it, so it
 * needed no migration. From the first install on, every schema change needs a migration
 * (CLAUDE.md rule 10): raise [version][Database.version], write a Migration, pass it to
 * addMigrations in [open], and commit the new JSON that Room writes to app/schemas.
 *
 * Renaming a stored enum constant also needs a migration, one that rewrites the stored text. That
 * covers Kanakku's own enums and the parser's (Bank, Instrument, Direction, Channel, TxnHint).
 * Room's schema check does not notice such a rename, and old rows would then fail to load.
 */
@Database(
    entities = [
        AccountEntity::class,
        AccountCardEntity::class,
        RawMessageEntity::class,
        TransactionEntity::class,
        CategoryEntity::class,
        RuleEntity::class,
        MerchantMemoryEntity::class,
        CardCycleEntity::class,
        SettingEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ColumnTypeConverters(Converters::class)
abstract class KanakkuDatabase : RoomDatabase() {
    /** Accounts, cards and cash. Room writes the body of each of these functions. */
    abstract fun accounts(): AccountDao

    /** Stored SMS. */
    abstract fun rawMessages(): RawMessageDao

    /** The ledger. */
    abstract fun transactions(): TransactionDao

    /** Categories. */
    abstract fun categories(): CategoryDao

    /** Your categorisation rules. */
    abstract fun rules(): RuleDao

    /** Correction memory. */
    abstract fun merchantMemory(): MerchantMemoryDao

    /** Card statements. */
    abstract fun cardCycles(): CardCycleDao

    /** Settings. */
    abstract fun settings(): SettingsDao

    /** What the parse step reads and writes. A DAO adds no table, so the schema is unchanged. */
    abstract fun parseResults(): ParseDao

    // A companion object holds what other languages call static members: KanakkuDatabase.open(context).
    companion object {
        /** The database file's name in the app's databases folder. */
        const val FILE_NAME = "kanakku.db"

        /** The wrapped key lives in no_backup, a folder Android never copies into backups. */
        private const val KEY_FILE_NAME = "kanakku-db.key"

        /**
         * Gets the database key, unwrapping it with the Android Keystore (or making it on first
         * run), and builds the database with the SQLCipher driver.
         *
         * Room opens the file only when the first query runs, on [Dispatchers.IO]. Right after it
         * opens, the encryption check runs: a database that is not encrypted fails every query
         * with [DatabaseNotEncryptedException]. A key that cannot be read throws
         * DatabaseKeyException here. There is no destructive fallback: a missing migration fails
         * loudly instead of wiping the ledger.
         */
        fun open(context: Context): KanakkuDatabase {
            val appContext = context.applicationContext
            // getDatabasePath also makes the databases folder if it is missing.
            val databaseFile = appContext.getDatabasePath(FILE_NAME)
            val keyStore = DatabaseKeyStore(
                keyFile = File(appContext.noBackupFilesDir, KEY_FILE_NAME),
                databaseFile = databaseFile,
                wrappingKeys = KeystoreWrappingKey(),
            )
            val key = keyStore.loadOrCreate()
            val passphrase = try {
                SqlCipherKey.rawKeyPassphrase(key)
            } finally {
                key.fill(0)
            }

            // SQLCipher's native code must be loaded before its driver is used.
            System.loadLibrary("sqlcipher")
            // The driver keeps this passphrase array, not a copy, and keys every new connection
            // from it, so it must stay intact while the database is in use. It is the only copy of
            // the key left in memory; the 32-byte key above is already zeroed.
            return Room.databaseBuilder<KanakkuDatabase>(appContext, databaseFile.absolutePath)
                .setDriver(SQLCipherDriver(passphrase, null, null))
                .setQueryCoroutineContext(Dispatchers.IO)
                .addCallback(EncryptionCheckCallback(databaseFile))
                .build()
        }
    }
}

/**
 * Runs the encryption check each time Room opens the database. By then the file's first page is on
 * disk: creating a database writes it, and so does switching it to write-ahead logging.
 */
private class EncryptionCheckCallback(private val databaseFile: File) : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) {
        EncryptionCheck.requireEncrypted(databaseFile)
    }
}
