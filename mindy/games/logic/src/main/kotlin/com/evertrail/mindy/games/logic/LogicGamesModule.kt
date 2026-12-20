package com.evertrail.mindy.games.logic

import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class LogicGamesModule {
    @Binds @IntoSet abstract fun bindSequenceBuilder(plugin: SequenceBuilderPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindBiasMirror(plugin: BiasMirrorPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPriorShift(plugin: PriorShiftPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindBigBet(plugin: BigBetPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPathArchitect(plugin: PathArchitectPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindLogicChains(plugin: LogicChainsPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindErrandMaster(plugin: ErrandMasterPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindSymbolShift(plugin: SymbolShiftPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindLogicThread(plugin: LogicThreadPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindChangeRight(plugin: ChangeRightPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPackIt3D(plugin: PackIt3DPlugin): BrainGamePlugin
}
