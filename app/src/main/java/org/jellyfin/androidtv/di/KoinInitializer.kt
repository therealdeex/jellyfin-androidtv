package org.jellyfin.androidtv.di

import android.content.Context
import androidx.startup.Initializer
import org.jellyfin.androidtv.LogInitializer
import org.jellyfin.androidtv.fork.di.forkModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin

class KoinInitializer : Initializer<KoinApplication> {
	override fun create(context: Context): KoinApplication = startKoin {
		androidContext(context)

		modules(
			androidModule,
			appModule,
			authModule,
			playbackModule,
			preferenceModule,
			utilsModule,
			forkModule, // Fork
		)
	}

	override fun dependencies() = listOf(LogInitializer::class.java)
}

