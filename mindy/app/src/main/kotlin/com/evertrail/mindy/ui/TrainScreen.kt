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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.GameIconCatalog
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.GameSpec

enum class TrainFilter { ALL, CORE_FIVE, SPEED, FOCUS, MEMORY, FLEXIBILITY, LOGIC }

@Composable
fun TrainScreen(
    selectedFilter: TrainFilter,
    onSelectFilter: (TrainFilter) -> Unit,
    savedTiers: Map<GameId, Int>,
    playedTodayIds: Set<GameId>,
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
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Training Library",
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${allGames.size} adaptive neurological exercises · All unlocked",
                    fontFamily = MindyBodyFont,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
        }

        // Search field
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                text = "Search 51 games, Stroop, UFOV, N-Back...",
                                fontFamily = MindyBodyFont,
                                fontSize = 13.sp,
                                color = palette.textMuted,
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
                                fontSize = 13.sp,
                                color = palette.textPrimary,
                            ),
                            cursorBrush = SolidColor(palette.ritualViolet),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { searchQuery = "" },
                        )
                    }
                }
            }
        }

        // Horizontal filter pills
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
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pills.forEach { (filter, label) ->
                    val selected = filter == selectedFilter
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSelectFilter(filter) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) palette.textPrimary else palette.surfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (selected) palette.textPrimary else palette.hairline,
                        ),
                    ) {
                        Text(
                            text = label,
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (selected) palette.canvas else palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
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
                        text = "No matching exercises found.",
                        fontFamily = MindyBodyFont,
                        fontSize = 14.sp,
                        color = palette.textMuted,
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
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent),
                            )
                            Text(
                                text = category.displayName,
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = palette.textPrimary,
                            )
                        }
                        Text(
                            text = "${games.size} ${if (games.size == 1) "exercise" else "exercises"}",
                            fontFamily = MindyBodyFont,
                            fontSize = 12.sp,
                            color = palette.textMuted,
                        )
                    }
                }

                items(items = games, key = { it.id.name }) { spec ->
                    GameLibraryRow(
                        spec = spec,
                        tier = savedTiers[spec.id] ?: 1,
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
    tier: Int,
    completedToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    val accent = spec.category.accentColor(palette)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = GameIconCatalog.iconFor(spec.id),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.title,
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = spec.tagline,
                    fontFamily = MindyBodyFont,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Text(
                    text = "T$tier",
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            Surface(
                modifier = Modifier.size(34.dp),
                shape = CircleShape,
                color = if (completedToday) palette.flexEmerald.copy(alpha = 0.16f) else accent.copy(alpha = 0.12f),
                border = BorderStroke(
                    1.dp,
                    if (completedToday) palette.flexEmerald.copy(alpha = 0.5f) else accent.copy(alpha = 0.35f),
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (completedToday) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                        contentDescription = if (completedToday) "Completed today" else "Play",
                        tint = if (completedToday) palette.flexEmerald else accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
