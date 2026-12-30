package com.example.cleannotes.di

import com.example.cleannotes.ai.data.DataStoreAISettingsRepository
import com.example.cleannotes.ai.data.KeystoreSecureStore
import com.example.cleannotes.ai.domain.AIProvider
import com.example.cleannotes.ai.domain.AISettingsRepository
import com.example.cleannotes.ai.domain.SecureStore
import com.example.cleannotes.ai.providers.central.CentralAIClient
import com.example.cleannotes.ai.providers.central.CentralAIGateway
import com.example.cleannotes.ai.providers.gemini.GeminiProvider
import com.example.cleannotes.ai.services.AIClock
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AiProviderModule {
	/** A new vendor adds one more `@IntoSet` provider here. */
	@Provides @Singleton @IntoSet fun gemini(): AIProvider = GeminiProvider()

	@Provides fun clock(): AIClock = AIClock(System::currentTimeMillis)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AiStorageModule {
	@Binds
	@Singleton
	abstract fun settings(implementation: DataStoreAISettingsRepository): AISettingsRepository

	@Binds @Singleton abstract fun secureStore(implementation: KeystoreSecureStore): SecureStore

	@Binds @Singleton abstract fun centralGateway(implementation: CentralAIClient): CentralAIGateway
}
