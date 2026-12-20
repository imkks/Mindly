package com.evertrail.mindy.games.speed

import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class SpeedGamesModule {
    @Binds @IntoSet abstract fun bindSignalSweep(plugin: SignalSweepPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPeripheralPulse(plugin: PeripheralPulsePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindVelocityGrid(plugin: VelocityGridPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindFlashTap(plugin: FlashTapPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindRapidCompare(plugin: RapidComparePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindBlinkCatch(plugin: BlinkCatchPlugin): BrainGamePlugin
}
