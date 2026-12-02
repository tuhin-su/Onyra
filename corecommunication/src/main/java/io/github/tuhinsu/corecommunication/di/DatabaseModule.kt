package io.github.tuhinsu.corecommunication.di

import android.content.Context
import androidx.room.Room
import io.github.tuhinsu.corecommunication.data.db.QRMeshDatabase
import io.github.tuhinsu.corecommunication.data.db.dao.KeyVersionDao
import io.github.tuhinsu.corecommunication.data.db.dao.MessageDao
import io.github.tuhinsu.corecommunication.data.db.dao.OnionServiceDao
import io.github.tuhinsu.corecommunication.data.db.dao.PeerDao
import io.github.tuhinsu.corecommunication.data.db.dao.RotationDao
import io.github.tuhinsu.corecommunication.data.db.dao.SessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): QRMeshDatabase {
        return Room.databaseBuilder(
            context,
            QRMeshDatabase::class.java,
            QRMeshDatabase.DB_NAME
        )
            .addMigrations(QRMeshDatabase.MIGRATION_1_2, QRMeshDatabase.MIGRATION_2_3)
            .build()
    }

    @Provides fun providePeerDao(db: QRMeshDatabase): PeerDao = db.peerDao()
    @Provides fun provideOnionServiceDao(db: QRMeshDatabase): OnionServiceDao = db.onionServiceDao()
    @Provides fun provideKeyVersionDao(db: QRMeshDatabase): KeyVersionDao = db.keyVersionDao()
    @Provides fun provideSessionDao(db: QRMeshDatabase): SessionDao = db.sessionDao()
    @Provides fun provideRotationDao(db: QRMeshDatabase): RotationDao = db.rotationDao()
    @Provides fun provideMessageDao(db: QRMeshDatabase): MessageDao = db.messageDao()
}
