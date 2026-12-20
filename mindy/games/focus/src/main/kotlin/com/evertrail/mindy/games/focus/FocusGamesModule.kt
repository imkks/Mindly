package com.evertrail.mindy.games.focus

import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class FocusGamesModule {
    @Binds @IntoSet abstract fun bindFocusGrid(plugin: FocusGridPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindDualAttention(plugin: DualAttentionPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindInhibitGate(plugin: InhibitGatePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindColorInterference(plugin: ColorInterferencePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindTempoBind(plugin: TempoBindPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindGlitchSense(plugin: GlitchSensePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindTargetDrift(plugin: TargetDriftPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindNoiseFilter(plugin: NoiseFilterPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindLeadLine(plugin: LeadLinePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindReceiptDetective(plugin: ReceiptDetectivePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindRealityDrift(plugin: RealityDriftPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindSoundDetective(plugin: SoundDetectivePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindSpotTheDifference(plugin: SpotTheDifferencePlugin): BrainGamePlugin
}
