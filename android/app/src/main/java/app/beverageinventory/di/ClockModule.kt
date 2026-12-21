package app.beverageinventory.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock

/** The clock the app reads time from. Tests replace it with a fixed clock. */
@Module
@InstallIn(SingletonComponent::class)
object ClockModule {

    @Provides
    fun clock(): Clock = Clock.systemDefaultZone()
}
