package com.ngas.smctrader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import com.ngas.smctrader.model.Direction
import com.ngas.smctrader.model.SLType
import com.ngas.smctrader.model.TPType
import com.ngas.smctrader.ui.theme.TradingColors

@Composable
fun TradingPanel(
    modifier: Modifier = Modifier,
    currentPrice: Double,
    ltp: Double,
    dailyPnL: Double,
    isPaperTrading: Boolean,
    isSuspended: Boolean,
    suspensionReason: String,
    suspensionRemainingMinutes: Int,
    quantity: Int,
    onQuantityChange: (Int) -> Unit,
    slType: SLType,
    onSLTypeChange: (SLType) -> Unit,
    tpType: TPType,
    onTPTypeChange: (TPType) -> Unit,
    onBuyClick: () -> Unit,
    onSellClick: () -> Unit,
    onSuspendClick: () -> Unit,
    onResumeClick: () -> Unit,
    onSquareOffClick: () -> Unit,
    onTogglePaperClick: () -> Unit,
    predictedSL: Double? = null,
    predictedTP: Double? = null,
    predictedDirection: Direction? = null
) {
    val slText = remember { mutableStateOf(predictedSL?.let { String.format("%.2f", it) } ?: "") }
    val tpText = remember { mutableStateOf(predictedTP?.let { String.format("%.2f", it) } ?: "") }

    // Update predicted values when they change
    androidx.compose.runtime.LaunchedEffect(predictedSL, predictedTP) {
        predictedSL?.let { slText.value = String.format("%.2f", it) }
        predictedTP?.let { tpText.value = String.format("%.2f", it) }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = Color(0xFF1E1E1E),
            contentColor = TradingColors.TextPrimary
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with P&L and Paper Trading Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "📊 Trading Panel",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isPaperTrading) "📝 PAPER" else "💰 LIVE",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPaperTrading) Color(0xFF2196F3) else TradingColors.BullishGreen
                        )
                        Text(
                            text = "P&L: ₹${String.format("%.2f", dailyPnL)}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (dailyPnL >= 0) TradingColors.BullishGreen else TradingColors.BearishRed,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                androidx.compose.material3.Switch(
                    checked = isPaperTrading,
                    onCheckedChange = { _ -> onTogglePaperClick() },
                    colors = androidx.compose.material3.SwitchDefaults.colors(
                        checkedThumbColor = if (isPaperTrading) Color(0xFF2196F3) else TradingColors.BullishGreen,
                        checkedTrackColor = if (isPaperTrading) Color(0xFF2196F3).copy(alpha = 0.3f) else TradingColors.BullishGreen.copy(alpha = 0.3f),
                        uncheckedThumbColor = TradingColors.NeutralGrey,
                        uncheckedTrackColor = TradingColors.NeutralGrey.copy(alpha = 0.3f)
                    )
                )
            }

            // Suspension Banner
            if (isSuspended) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = TradingColors.BearishRed.copy(alpha = 0.2f),
                        contentColor = TradingColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "⛔ TRADING SUSPENDED",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TradingColors.BearishRed
                            )
                            Text(
                                text = "${suspensionRemainingMinutes} min left",
                                fontSize = 12.sp,
                                color = TradingColors.BearishRed,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text(
                            text = suspensionReason,
                            fontSize = 12.sp,
                            color = TradingColors.TextSecondary
                        )
                        Button(
                            onClick = onResumeClick,
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = TradingColors.BullishGreen,
                                contentColor = Color.White
                            )
                        ) {
                            Text("▶️ Resume Trading", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Quantity Selector
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    Text("📦 Quantity (Lots)", fontSize = 14.sp, color = TradingColors.TextSecondary)
                    Text("${quantity / 250} lots (${quantity} units)", fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
                }

                Slider(
                    modifier = Modifier.fillMaxWidth(),
                    value = (quantity / 250).toFloat(),
                    onValueChange = { onQuantityChange((it * 250).toInt()) },
                    valueRange = 1f..10f,
                    steps = 9,
                    colors = androidx.compose.material3.SliderDefaults.colors(
                        activeTrackColor = TradingColors.BullishGreen,
                        activeTickColor = TradingColors.BullishGreen,
                        inactiveTrackColor = TradingColors.NeutralGrey.copy(alpha = 0.3f),
                        thumbColor = TradingColors.BullishGreen
                    )
                )
            }

            // SL/TP Type Selectors
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // SL Type
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("🛡️ SL Type", fontSize = 12.sp, color = TradingColors.TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SLType.values().forEach { type ->
                            androidx.compose.material3.FilterChip(
                                selected = slType == type,
                                onClick = { onSLTypeChange(type) },
                                label = { Text(type.name.replace("_", " "), fontSize = 10.sp) },
                                colors = androidx.compose.material3.FilterChipDefaults.colors(
                                    selectedContainerColor = TradingColors.BearishRed.copy(alpha = 0.3f),
                                    unselectedContainerColor = Color(0xFF2A2A2A),
                                    labelColor = if (slType == type) TradingColors.BearishRed else TradingColors.TextSecondary
                                )
                            )
                        }
                    }
                }

                // TP Type
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("🎯 TP Type", fontSize = 12.sp, color = TradingColors.TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TPType.values().forEach { type ->
                            androidx.compose.material3.FilterChip(
                                selected = tpType == type,
                                onClick = { onTPTypeChange(type) },
                                label = { Text(type.name.replace("_", " "), fontSize = 10.sp) },
                                colors = androidx.compose.material3.FilterChipDefaults.colors(
                                    selectedContainerColor = TradingColors.BullishGreen.copy(alpha = 0.3f),
                                    unselectedContainerColor = Color(0xFF2A2A2A),
                                    labelColor = if (tpType == type) TradingColors.BullishGreen else TradingColors.TextSecondary
                                )
                            )
                        }
                    }
                }
            }

            // SL/TP Input Fields (with predicted values)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // SL Input
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("🛡️ Stop Loss", fontSize = 12.sp, color = TradingColors.BearishRed)
                    OutlinedTextField(
                        value = slText.value,
                        onValueChange = { slText.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = androidx.compose.ui.text.input.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Next
                        ),
                        colors = androidx.compose.material3.TextFieldDefaults.outlinedTextFieldColors(
                            containerColor = Color(0xFF2A2A2A),
                            focusedBorderColor = TradingColors.BearishRed,
                            unfocusedBorderColor = TradingColors.NeutralGrey.copy(alpha = 0.5f),
                            textColor = TradingColors.TextPrimary
                        )
                    )
                }

                // TP Input
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("🎯 Take Profit", fontSize = 12.sp, color = TradingColors.BullishGreen)
                    OutlinedTextField(
                        value = tpText.value,
                        onValueChange = { tpText.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = androidx.compose.ui.text.input.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done
                        ),
                        colors = androidx.compose.material3.TextFieldDefaults.outlinedTextFieldColors(
                            containerColor = Color(0xFF2A2A2A),
                            focusedBorderColor = TradingColors.BullishGreen,
                            unfocusedBorderColor = TradingColors.NeutralGrey.copy(alpha = 0.5f),
                            textColor = TradingColors.TextPrimary
                        )
                    )
                }
            }

            // Action Buttons
            if (!isSuspended) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Buy Button
                    Button(
                        onClick = onBuyClick,
                        modifier = Modifier.fillMaxWidth().weight(1f).height(56.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = TradingColors.BullishGreen,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("🟢 BUY", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            if (predictedDirection == Direction.LONG) {
                                Text("Entry: ${String.format("%.2f", ltp)} | SL: ${slText.value} | TP: ${tpText.value}",
                                    fontSize = 10.sp, color = Color.White.copy(alpha = 0.9f))
                            }
                        }
                    }

                    // Sell Button
                    Button(
                        onClick = onSellClick,
                        modifier = Modifier.fillMaxWidth().weight(1f).height(56.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = TradingColors.BearishRed,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("🔴 SELL", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            if (predictedDirection == Direction.SHORT) {
                                Text("Entry: ${String.format("%.2f", ltp)} | SL: ${slText.value} | TP: ${tpText.value}",
                                    fontSize = 10.sp, color = Color.White.copy(alpha = 0.9f))
                            }
                        }
                    }
                }
            } else {
                Button(
                    onClick = onResumeClick,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = TradingColors.BullishGreen,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("▶️ Resume Trading", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Square Off Button
            Button(
                onClick = onSquareOffClick,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFF9800),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("⚡ SQUARE OFF ALL", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            // Suspend Button (when not suspended)
            if (!isSuspended) {
                Button(
                    onClick = onSuspendClick,
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF9E9E9E).copy(alpha = 0.3f),
                        contentColor = TradingColors.TextSecondary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("⏸️ Suspend Trading (30 min)", fontSize = 14.sp)
                }
            }
        }
    }
}