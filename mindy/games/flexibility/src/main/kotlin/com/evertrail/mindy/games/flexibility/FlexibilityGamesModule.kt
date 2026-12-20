package com.evertrail.mindy.games.flexibility

import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class FlexibilityGamesModule {
    @Binds @IntoSet abstract fun bindRuleSwitch(plugin: RuleSwitchPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindShapeSort(plugin: ShapeSortPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindContextSwitch(plugin: ContextSwitchPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindPhaseShift(plugin: PhaseShiftPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindCrossWire(plugin: CrossWirePlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindMultiMatch(plugin: MultiMatchPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindSplitSelf(plugin: SplitSelfPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindMentalSprint(plugin: MentalSprintPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindRapidLexicon(plugin: RapidLexiconPlugin): BrainGamePlugin
    @Binds @IntoSet abstract fun bindRotateSolve3D(plugin: RotateSolve3DPlugin): BrainGamePlugin
}
