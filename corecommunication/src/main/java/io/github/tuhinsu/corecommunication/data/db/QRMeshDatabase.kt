package io.github.tuhinsu.corecommunication.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.tuhinsu.corecommunication.data.db.dao.KeyVersionDao
import io.github.tuhinsu.corecommunication.data.db.dao.MessageDao
import io.github.tuhinsu.corecommunication.data.db.dao.OnionServiceDao
import io.github.tuhinsu.corecommunication.data.db.dao.PeerDao
import io.github.tuhinsu.corecommunication.data.db.dao.RotationDao
import io.github.tuhinsu.corecommunication.data.db.dao.SessionDao
import io.github.tuhinsu.corecommunication.data.db.entity.DbConverters
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.data.db.entity.MessageEntity
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceEntity
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.db.entity.SessionEntity

@Database(
    entities = [
        PeerEntity::class,
        OnionServiceEntity::class,
        KeyVersionEntity::class,
        SessionEntity::class,
        RotationEntity::class,
        MessageEntity::class
    ],
    version = 3,
    exportSchema = true
)
@TypeConverters(DbConverters::class)
abstract class QRMeshDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun onionServiceDao(): OnionServiceDao
    abstract fun keyVersionDao(): KeyVersionDao
    abstract fun sessionDao(): SessionDao
    abstract fun rotationDao(): RotationDao
    abstract fun messageDao(): MessageDao

    companion object {
        const val DB_NAME = "qrmesh.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `messages` (
                        `id` TEXT NOT NULL,
                        `peerId` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_peerId` ON `messages` (`peerId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_peerId_timestamp` ON `messages` (`peerId`, `timestamp`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `rotations` ADD COLUMN `newIdentityPublicKey` TEXT")
                db.execSQL("ALTER TABLE `rotations` ADD COLUMN `serializedPayload` TEXT")
            }
        }
    }
}
