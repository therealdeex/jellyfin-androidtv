package org.jellyfin.androidtv.fork.di

import org.jellyfin.androidtv.fork.nav.LibraryTabs
import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.androidtv.fork.stage.StageController
import org.jellyfin.androidtv.fork.trailer.TrailerRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val forkModule = module {
	single { ForkPreferences(get()) }
	single { TrailerRepository(get()) }
	single { LibraryTabs(get(), get()) }
	single { StageController(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
}
