package com.qrmesh.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.qrmesh.app.data.db.dao.KeyVersionDao
import com.qrmesh.app.data.db.dao.OnionServiceDao
import com.qrmesh.app.data.db.dao.PeerDao
import com.qrmesh.app.data.db.dao.RotationDao
import com.qrmesh.app.data.db.dao.SessionDao
import com.qrmesh.app.data.db.entity.DbConverters
import com.qrmesh.app.data.db.entity.KeyVersionEntity
import com.qrmesh.app.data.db.entity.OnionServiceEntity
import com.qrmesh.app.data.db.entity.PeerEntity
import com.qrmesh.app.data.db.entity.RotationEntity
import com.qrmesh.app.data.db.entity.SessionEntity

@Database(
    entities = [
        PeerEntity::class,
        OnionServiceEntity::class,
        KeyVersionEntity::class,
        SessionEntity::class,
        RotationEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(DbConverters::class)
abstract class QRMeshDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun onionServiceDao(): OnionServiceDao
    abstract fun keyVersionDao(): KeyVersionDao
    abstract fun sessionDao(): SessionDao
    abstract fun rotationDao(): RotationDao

    companion object {
        const val DB_NAME = "qrmesh.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved for future schema migrations.
            }
        }
    }
}
