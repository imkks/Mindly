package com.evertrail.mindy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.GameTierEntity
import com.evertrail.mindy.core.designsystem.GameIconCatalog
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.GameSpec
import com.evertrail.mindy.engine.gamehost.BrainGamePlugin

enum class TrainFilter { ALL, CORE_FIVE, SPEED, FOCUS, MEMORY, FLEXIBILITY, LOGIC }

@Composable
fun TrainScreen(
    selectedFilter: TrainFilter,
    onSelectFilter: (TrainFilter) -> Unit,
    savedTiers: Map<GameId, Int>,
    savedProgress: Map<GameId, GameTierEntity> = emptyMap(),
    playedTodayIds: Set<GameId>,
    pluginsById: Map<GameId, BrainGamePlugin>,
    onLaunchGame: (GameId) -> Unit,
) {
    val palette = LocalMindyPalette.current
    var searchQuery by remember { mutableStateOf("") }

    val allGames = remember { GameCatalog.allGames }
    val filteredGames = remember(selectedFilter, searchQuery) {
        val byChip = when (selectedFilter) {
            TrainFilter.ALL -> allGames
            TrainFilter.CORE_FIVE -> allGames.filter { it.isCoreStarter }
            TrainFilter.SPEED -> GameCatalog.byCategory(CognitiveCategory.SPEED)
            TrainFilter.FOCUS -> GameCatalog.byCategory(CognitiveCategory.FOCUS)
            TrainFilter.MEMORY -> GameCatalog.byCategory(CognitiveCategory.MEMORY)
            TrainFilter.FLEXIBILITY -> GameCatalog.byCategory(CognitiveCategory.FLEXIBILITY)
            TrainFilter.LOGIC -> GameCatalog.byCategory(CognitiveCategory.LOGIC)
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) byChip else byChip.filter {
            it.title.lowercase().contains(q) ||
                it.tagline.lowercase().contains(q) ||
                it.paradigm.lowercase().contains(q) ||
                it.category.displayName.lowercase().contains(q)
        }
    }

    val categoryOrder = remember {
        listOf(
            CognitiveCategory.SPEED,
            CognitiveCategory.MEMORY,
            CognitiveCategory.FOCUS,
            CognitiveCategory.LOGIC,
            CognitiveCategory.FLEXIBILITY,
        )
    }
    val grouped = remember(filteredGames) {
        categoryOrder.mapNotNull { cat ->
            val list = filteredGames.filter { it.category == cat }
            if (list.isEmpty()) null else cat to list
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
        contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header
        item {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Training library",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        color = palette.textPrimary,
                    ),
                )
                Text(
                    text = "${allGames.size} exercises · 5 domains",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontFeatureSettings = "tnum",
                        color = palette.textSecondary,
                    ),
                )
            }
        }

        // Search field
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search exercises",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textMuted,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" },
                        )
                    }
                }
            }
        }

        // Horizontal filter controls
        item {
            val pills = listOf(
                TrainFilter.ALL to "All (51)",
                TrainFilter.CORE_FIVE to "Core 5",
                TrainFilter.SPEED to "Speed (6)",
                TrainFilter.FOCUS to "Focus (13)",
                TrainFilter.MEMORY to "Memory (11)",
                TrainFilter.FLEXIBILITY to "Flexibility (10)",
                TrainFilter.LOGIC to "Logic (11)",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pills.forEach { (filter, label) ->
                    val selected = filter == selectedFilter
                    val chipAccent = when (filter) {
                        TrainFilter.SPEED -> palette.speedCyan
                        TrainFilter.FOCUS -> palette.focusSky
                        TrainFilter.MEMORY -> palette.memoryViolet
                        TrainFilter.FLEXIBILITY -> palette.flexEmerald
                        TrainFilter.LOGIC -> palette.logicRose
                        TrainFilter.ALL, TrainFilter.CORE_FIVE -> null
                    }
                    val fillColor = when {
                        selected && chipAccent != null -> chipAccent
                        selected -> palette.textPrimary
                        else -> palette.surfaceCard
                    }
                    val borderColor = when {
                        selected -> fillColor
                        else -> palette.hairline
                    }
                    val textColor = when {
                        selected && chipAccent != null -> if (chipAccent.luminance() > 0.35f) Color(0xFF141415) else Color.White
                        selected -> palette.canvas
                        else -> palette.textSecondary
                    }
                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectFilter(filter) },
                        shape = RoundedCornerShape(8.dp),
                        color = fillColor,
                        border = BorderStroke(1.dp, borderColor),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!selected && chipAccent != null) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(chipAccent),
                                )
                            }
                            Text(
                                text = label,
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontFeatureSettings = "tnum",
                                    color = textColor,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (grouped.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp, horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No matching exercises",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textMuted,
                        ),
                    )
                }
            }
        } else {
            grouped.forEach { (category, games) ->
                item(key = "header_${category.name}") {
                    val accent = category.accentColor(palette)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Text(
                                text = category.displayName,
                                style = TextStyle(
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textPrimary,
                                ),
                            )
                        }
                        Text(
                            text = "${games.size}",
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.textMuted,
                            ),
                        )
                    }
                }

                items(items = games, key = { it.id.name }) { spec ->
                    GameLibraryRow(
                        spec = spec,
                        plugin = pluginsById[spec.id],
                        tier = savedTiers[spec.id] ?: 1,
                        progress = savedProgress[spec.id],
                        completedToday = spec.id in playedTodayIds,
                        onClick = { onLaunchGame(spec.id) },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GameLibraryRow(
    spec: GameSpec,
    plugin: BrainGamePlugin?,
    tier: Int,
    progress: GameTierEntity?,
    completedToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    val accent = spec.category.accentColor(palette)
    val microTag = when {
        spec.id.name.endsWith("_3D") -> "3D"
        plugin?.supportsMemoryThread == true -> "Recall"
        spec.isCoreStarter -> "Core"
        else -> null
    }
    val isPlayed = progress != null && progress.sessionsPlayed > 0
    val masteryBlocks = if (isPlayed) ((tier + 1) / 2).coerceIn(1, 5) else 0

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = if (palette.isDark) accent.copy(alpha = 0.12f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (plugin != null) {
                        plugin.CardPreviewGlyph(modifier = Modifier.size(28.dp))
                    } else {
                        Icon(
                            imageVector = GameIconCatalog.iconFor(spec.id),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = spec.title,
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            color = palette.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (microTag != null) {
                        Text(
                            text = microTag,
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = palette.textMuted,
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.surfaceElevated)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = spec.tagline,
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = palette.textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (isPlayed) DifficultyCurves.formatTierBadge(tier) else "New",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = if (isPlayed && tier > 10) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        fontFeatureSettings = "tnum",
                        color = if (isPlayed && tier > 10) accent else palette.textMuted,
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(5) { blockIdx ->
                        Box(
                            modifier = Modifier
                                .size(width = 5.dp, height = 3.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    when {
                                        blockIdx >= masteryBlocks -> palette.surfaceElevated
                                        tier > 1 -> accent
                                        else -> accent.copy(alpha = 0.55f)
                                    },
                                ),
                        )
                    }
                }
            }

            Icon(
                imageVector = if (completedToday) Icons.Rounded.Check else Icons.Rounded.ChevronRight,
                contentDescription = if (completedToday) "Completed today" else "Open exercise",
                tint = if (completedToday) palette.positive else palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
