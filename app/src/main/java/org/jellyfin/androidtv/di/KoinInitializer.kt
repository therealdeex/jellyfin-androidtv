package org.jellyfin.androidtv.di

import android.content.Context
import androidx.startup.Initializer
import coil3.ImageLoader
import coil3.SingletonImageLoader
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
	}.also { application ->
		// Fork: Compose loads images with Coil's own loader by default, which keeps a second and larger image cache
		SingletonImageLoader.setSafe { application.koin.get<ImageLoader>() }
	}

	override fun dependencies() = listOf(LogInitializer::class.java)
}

