package com.ngas.smctrader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngas.smctrader.smc.CommentaryEngine
import com.ngas.smctrader.ui.theme.TradingColors

@Composable
fun CommentaryPanel(
    modifier: Modifier = Modifier,
    commentaries: List<CommentaryEngine.Commentary>,
    onClear: () -> Unit,
    autoScroll: Boolean = true
) {
    var showTimestamps by remember { mutableStateOf(true) }
    var filterPriority by remember { mutableStateOf<CommentaryEngine.Priority?>(null) }

    val filteredCommentaries = commentaries
        .filter { filterPriority == null || it.priority == filterPriority }
        .reversed() // Latest first

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(300.dp)
            .padding(8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = Color(0xFF1E1E1E),
            contentColor = TradingColors.TextPrimary
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "💬 Live Commentary",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TradingColors.TextPrimary
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (showTimestamps) "🕐 ON" else "🕐 OFF",
                        fontSize = 10.sp,
                        color = if (showTimestamps) TradingColors.BullishGreen else TradingColors.NeutralGrey
                    )
                    IconButton(onClick = { showTimestamps = !showTimestamps }) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Filled.AccessTime,
                            contentDescription = "Toggle timestamps",
                            tint = TradingColors.TextSecondary
                        )
                    }

                    // Priority filter
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            filterPriority = when (filterPriority) {
                                null -> CommentaryEngine.Priority.CRITICAL
                                CommentaryEngine.Priority.CRITICAL -> CommentaryEngine.Priority.HIGH
                                CommentaryEngine.Priority.HIGH -> CommentaryEngine.Priority.MEDIUM
                                CommentaryEngine.Priority.MEDIUM -> CommentaryEngine.Priority.LOW
                                CommentaryEngine.Priority.LOW -> null
                            }
                        },
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = TradingColors.TextPrimary,
                            outlinedBorderColor = TradingColors.NeutralGrey.copy(alpha = 0.5f)
                        )
                    ) {
                        Text(
                            text = when (filterPriority) {
                                null -> "All"
                                CommentaryEngine.Priority.CRITICAL -> "🔴 Critical"
                                CommentaryEngine.Priority.HIGH -> "🟠 High"
                                CommentaryEngine.Priority.MEDIUM -> "🟡 Medium"
                                CommentaryEngine.Priority.LOW -> "🟢 Low"
                            },
                            fontSize = 10.sp
                        )
                    }

                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Filled.ClearAll,
                            contentDescription = "Clear history",
                            tint = TradingColors.TextSecondary
                        )
                    }
                }
            }

            // Commentary List
            androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    reverseLayout = true, // Latest at bottom
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                ) {
                    items(filteredCommentaries) { commentary ->
                        CommentaryItem(
                            commentary = commentary,
                            showTimestamp = showTimestamps
                        )
                    }
                }

                // Auto-scroll indicator
                if (autoScroll && commentaries.isNotEmpty()) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .align(androidx.compose.ui.Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "🔄 Auto-scroll",
                            fontSize = 10.sp,
                            color = TradingColors.BullishGreen.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CommentaryItem(
    commentary: CommentaryEngine.Commentary,
    showTimestamp: Boolean
) {
    val priorityColor = when (commentary.priority) {
        CommentaryEngine.Priority.CRITICAL -> TradingColors.BearishRed
        CommentaryEngine.Priority.HIGH -> Color(0xFFFF9800) // Orange
        CommentaryEngine.Priority.MEDIUM -> Color(0xFF2196F3) // Blue
        CommentaryEngine.Priority.LOW -> TradingColors.NeutralGrey
    }

    val typeIcon = when (commentary.type) {
        CommentaryEngine.CommentaryType.CANDLE_ANALYSIS -> "🕯️"
        CommentaryEngine.CommentaryType.FVG_FORMED -> "📊"
        CommentaryEngine.CommentaryType.FVG_FILLED -> "✅"
        CommentaryEngine.CommentaryType.IFVG_FLIP -> "🔄"
        CommentaryEngine.CommentaryType.CHOCH_DETECTED -> "⚡"
        CommentaryEngine.CommentaryType.CISD_DETECTED -> "🎯"
        CommentaryEngine.CommentaryType.OB_FORMED -> "🏦"
        CommentaryEngine.CommentaryType.OB_TESTED -> "👆"
        CommentaryEngine.CommentaryType.OB_MITIGATED -> "💥"
        CommentaryEngine.CommentaryType.TREND_CHANGE -> "📈"
        CommentaryEngine.CommentaryType.ENTRY_SIGNAL -> "🎯"
        CommentaryEngine.CommentaryType.SL_ADJUSTMENT -> "🛡️"
        CommentaryEngine.CommentaryType.TP_ADJUSTMENT -> "🎯"
        CommentaryEngine.CommentaryType.WARNING -> "⚠️"
        CommentaryEngine.CommentaryType.INFO -> "ℹ️"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = Color(0xFF2A2A2A),
            contentColor = TradingColors.TextPrimary
        ),
        shape = RoundedCornerShape(8.dp),
        elevation = 0.dp
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .background(
                    color = priorityColor.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(8.dp)
                )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = typeIcon,
                            fontSize = 16.sp
                        )
                        Text(
                            text = commentary.type.name.replace("_", " "),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = priorityColor
                        )
                    }

                    if (showTimestamp) {
                        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                            .format(java.util.Date(commentary.timestamp))
                        Text(
                            text = time,
                            fontSize = 10.sp,
                            color = TradingColors.TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Text(
                    text = commentary.hinglishText,
                    fontSize = 13.sp,
                    color = TradingColors.TextPrimary,
                    lineHeight = 20.sp,
                    maxLines = 8,
                    overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun LivePredictionCard(
    modifier: Modifier = Modifier,
    prediction: CommentaryEngine.LivePrediction?
) {
    if (prediction == null) return

    val direction = prediction.direction
    val isLong = direction == com.ngas.smctrader.model.Direction.LONG
    val isShort = direction == com.ngas.smctrader.model.Direction.SHORT
    val hasSetup = direction != null

    val bgColor = when {
        isLong -> TradingColors.BullishGreen.copy(alpha = 0.15f)
        isShort -> TradingColors.BearishRed.copy(alpha = 0.15f)
        else -> Color(0xFF2A2A2A)
    }

    val borderColor = when {
        isLong -> TradingColors.BullishGreen
        isShort -> TradingColors.BearishRed
        else -> TradingColors.NeutralGrey.copy(alpha = 0.5f)
    }

    Card(
        modifier = modifier.fillMaxWidth().padding(8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = bgColor,
            contentColor = TradingColors.TextPrimary
        ),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.ui.graphics.drawscope.BorderStroke(2.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        isLong -> "🟢 LONG SETUP"
                        isShort -> "🔴 SHORT SETUP"
                        else -> "⏳ WAITING FOR SETUP"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isLong -> TradingColors.BullishGreen
                        isShort -> TradingColors.BearishRed
                        else -> TradingColors.TextSecondary
                    }
                )

                if (hasSetup) {
                    Text(
                        text = "${(prediction.confidence * 100).toInt()}% Confidence",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = borderColor
                    )
                }
            }

            if (hasSetup) {
                // Entry Zone
                prediction.entryZone?.let { zone ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "📍 Entry Zone",
                            fontSize = 13.sp,
                            color = TradingColors.TextSecondary
                        )
                        Text(
                            text = "${String.format("%.2f", zone.low)} - ${String.format("%.2f", zone.high)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TradingColors.TextPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // SL
                prediction.stopLoss?.let { sl ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "🛡️ Stop Loss",
                            fontSize = 13.sp,
                            color = TradingColors.BearishRed
                        )
                        Text(
                            text = String.format("%.2f", sl),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TradingColors.BearishRed,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // Targets
                if (prediction.targets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        prediction.targets.forEachIndexed { index, target ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "🎯 Target ${index + 1}",
                                    fontSize = 12.sp,
                                    color = TradingColors.TextSecondary
                                )
                                Text(
                                    text = String.format("%.2f", target),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TradingColors.BullishGreen,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }

                // Risk:Reward
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "⚖️ Risk:Reward",
                        fontSize = 13.sp,
                        color = TradingColors.TextSecondary
                    )
                    Text(
                        text = "1 : ${String.format("%.1f", prediction.riskReward)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TradingColors.TextPrimary
                    )
                }

                // Time Estimate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "⏱️ Est. Time",
                        fontSize = 13.sp,
                        color = TradingColors.TextSecondary
                    )
                    Text(
                        text = prediction.timeEstimate,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TradingColors.TextPrimary
                    )
                }
            }

            // Reason / Summary
            Text(
                text = if (hasSetup) prediction.hinglishSummary else prediction.hinglishSummary,
                fontSize = 12.sp,
                color = TradingColors.TextPrimary.copy(alpha = 0.9f),
                lineHeight = 18.sp,
                maxLines = if (hasSetup) 6 else 3,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
            )
        }
    }
}