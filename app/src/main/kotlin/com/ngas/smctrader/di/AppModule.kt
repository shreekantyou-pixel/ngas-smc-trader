package com.ngas.smctrader.di

import android.content.Context
import com.ngas.smctrader.api.AngelOneApiClient
import com.ngas.smctrader.database.AppDatabase
import com.ngas.smctrader.manager.AlertManager
import com.ngas.smctrader.manager.SuspensionManager
import com.ngas.smctrader.repository.TradingRepository
import com.ngas.smctrader.smc.SMCEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAngelOneApiClient(@ApplicationContext context: Context): AngelOneApiClient {
        return AngelOneApiClient(
            apiKey = BuildConfig.ANGEL_API_KEY,
            clientId = BuildConfig.ANGEL_CLIENT_ID,
            password = BuildConfig.ANGEL_PASSWORD,
            totpSecret = BuildConfig.ANGEL_TOTP_SECRET
        )
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return AppDatabase.getInstance(context)
    }

    @Provides
    @Singleton
    fun provideSMCEngine(): SMCEngine {
        return SMCEngine()
    }

    @Provides
    @Singleton
    fun provideAlertManager(@ApplicationContext context: Context): AlertManager {
        return AlertManager(context)
    }

    @Provides
    @Singleton
    fun provideSuspensionManager(): SuspensionManager {
        return SuspensionManager()
    }

    @Provides
    @Singleton
    fun provideTradingRepository(
        apiClient: AngelOneApiClient,
        database: AppDatabase,
        smcEngine: SMCEngine
    ): TradingRepository {
        return TradingRepository(apiClient, database, smcEngine)
    }
}