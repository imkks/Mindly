package com.evertrail.mindy.games.memory

import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class MemoryGamesModule {
    @Binds @IntoSet abstract fun bindMemoryMatrix(plugin: MemoryMatrixPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindEchoGrid(plugin: EchoGridPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindNumberEcho(plugin: NumberEchoPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPatternRecall(plugin: PatternRecallPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindMarketRun(plugin: MarketRunPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindRoomRecall3D(plugin: RoomRecall3DPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindEchoStack(plugin: EchoStackPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindGhostPath(plugin: GhostPathPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPerceptionGap(plugin: PerceptionGapPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindFragmentLink(plugin: FragmentLinkPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindSceneRecall(plugin: SceneRecallPlugin): BrainGamePlugin
}
