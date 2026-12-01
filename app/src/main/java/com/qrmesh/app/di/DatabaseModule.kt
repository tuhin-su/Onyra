package com.qrmesh.app.di

import android.content.Context
import androidx.room.Room
import com.qrmesh.app.data.db.QRMeshDatabase
import com.qrmesh.app.data.db.dao.KeyVersionDao
import com.qrmesh.app.data.db.dao.OnionServiceDao
import com.qrmesh.app.data.db.dao.PeerDao
import com.qrmesh.app.data.db.dao.RotationDao
import com.qrmesh.app.data.db.dao.SessionDao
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
            .addMigrations(QRMeshDatabase.MIGRATION_1_2)
            .build()
    }

    @Provides fun providePeerDao(db: QRMeshDatabase): PeerDao = db.peerDao()
    @Provides fun provideOnionServiceDao(db: QRMeshDatabase): OnionServiceDao = db.onionServiceDao()
    @Provides fun provideKeyVersionDao(db: QRMeshDatabase): KeyVersionDao = db.keyVersionDao()
    @Provides fun provideSessionDao(db: QRMeshDatabase): SessionDao = db.sessionDao()
    @Provides fun provideRotationDao(db: QRMeshDatabase): RotationDao = db.rotationDao()
}
