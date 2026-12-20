package com.evertrail.mindy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.MemoryThreadEntity
import com.evertrail.mindy.core.designsystem.CategoryBadge
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
import kotlin.math.roundToInt

private val distractorPool = listOf(
    "Oats", "Almonds", "Matcha", "Olive Oil", "Lemons", "Blueberries",
    "Greek Yogurt", "Spinach", "Sourdough", "Walnuts", "Ginger", "Dark Cocoa",
    "Amber Key", "Cyan Compass", "Violet Lens", "Mint Prism", "Coral Seal",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryThreadRecallSheet(
    thread: MemoryThreadEntity,
    onSubmit: (List<String>) -> Float,
    onDismiss: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val expected = remember(thread.id) { thread.tokensCsv.split("|").filter { it.isNotBlank() } }
    val choices = remember(thread.id) {
        val distractors = distractorPool.filter { it !in expected }.shuffled().take(8 - expected.size.coerceAtMost(4))
        (expected + distractors).distinct().shuffled()
    }
    var selected by remember(thread.id) { mutableStateOf<Set<String>>(emptySet()) }
    var recallScore by remember(thread.id) { mutableStateOf<Float?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.surfaceCard,
        contentColor = palette.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CategoryBadge(
                label = "Delayed Recall",
                accentColor = palette.memoryViolet,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = thread.label,
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = palette.textPrimary,
                )
                if (recallScore == null) {
                    Text(
                        text = "Select the ${expected.size} items saved in your memory thread earlier (${selected.size}/${expected.size} chosen).",
                        fontFamily = MindyBodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            if (recallScore == null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { item ->
                                val isSel = item in selected
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            selected = if (isSel) selected - item else selected + item
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) palette.memoryViolet.copy(alpha = 0.16f) else palette.surfaceElevated,
                                    border = BorderStroke(
                                        width = if (isSel) 1.5.dp else 1.dp,
                                        color = if (isSel) palette.memoryViolet else palette.hairline,
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = item,
                                            fontFamily = MindyBodyFont,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                            fontSize = 13.sp,
                                            color = if (isSel) palette.textPrimary else palette.textSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                MindyPrimaryButton(
                    text = "Check Recall",
                    accentColor = palette.ritualViolet,
                    enabled = selected.isNotEmpty(),
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { recallScore = onSubmit(selected.toList()) },
                )
            } else {
                val pct = (recallScore!! * 100f).roundToInt()
                val scoreColor = if (pct >= 75) palette.flexEmerald else palette.activityOrange
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "$pct%",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            color = scoreColor,
                        )
                        Text(
                            text = "Retention accuracy · Original items: ${expected.joinToString(", ")}",
                            fontFamily = MindyBodyFont,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
                MindyPrimaryButton(
                    text = "Done",
                    accentColor = palette.ritualViolet,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss,
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
