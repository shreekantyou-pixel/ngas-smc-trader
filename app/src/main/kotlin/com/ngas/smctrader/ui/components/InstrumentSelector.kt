package com.ngas.smctrader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngas.smctrader.repository.MarketInstrument
import com.ngas.smctrader.repository.MarketSegment
import com.ngas.smctrader.ui.theme.TradingColors

@Composable
fun InstrumentSelector(
    modifier: Modifier = Modifier,
    instruments: List<MarketInstrument>,
    currentInstrument: MarketInstrument,
    onSelect: (MarketInstrument) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .padding(16.dp)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(500.dp)
                .padding(0.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = Color(0xFF1E1E1E),
                contentColor = TradingColors.TextPrimary
            ),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📈 Select Instrument",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = TradingColors.TextSecondary
                        )
                    }
                }

                // Segment Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MarketSegment.values().forEach { segment ->
                        val segmentInstruments = instruments.filter { it.segment == segment }
                        if (segmentInstruments.isNotEmpty()) {
                            val isSelected = currentInstrument.segment == segment
                            androidx.compose.material3.FilterChip(
                                selected = isSelected,
                                onClick = {
                                    // Select first instrument of this segment
                                    segmentInstruments.firstOrNull()?.let { onSelect(it) }
                                },
                                label = { Text(segment.name, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                colors = androidx.compose.material3.FilterChipDefaults.colors(
                                    selectedContainerColor = if (segment == MarketSegment.NSE) Color(0xFF2196F3).copy(alpha = 0.3f) else Color(0xFFFF9800).copy(alpha = 0.3f),
                                    unselectedContainerColor = Color(0xFF2A2A2A),
                                    labelColor = if (isSelected) (if (segment == MarketSegment.NSE) Color(0xFF2196F3) else Color(0xFFFF9800)) else TradingColors.TextSecondary
                                )
                            )
                        }
                    }
                }

                // Instrument List
                androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Group by segment
                        instruments.groupBy { it.segment }.forEach { (segment, segInstruments) ->
                            // Section header
                            item {
                                Text(
                                    text = segment.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (segment == MarketSegment.NSE) Color(0xFF2196F3) else Color(0xFFFF9800),
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                            }

                            // Instruments
                            items(segInstruments) { instrument ->
                                val isCurrent = instrument == currentInstrument
                                InstrumentItem(
                                    instrument = instrument,
                                    isSelected = isCurrent,
                                    onClick = { onSelect(instrument) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InstrumentItem(
    instrument: MarketInstrument,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val segmentColor = when (instrument.segment) {
        com.ngas.smctrader.repository.MarketSegment.NSE -> Color(0xFF2196F3)
        com.ngas.smctrader.repository.MarketSegment.MCX -> Color(0xFFFF9800)
    }

    val typeIcon = when (instrument.type) {
        com.ngas.smctrader.repository.InstrumentType.INDEX -> "📊"
        com.ngas.smctrader.repository.InstrumentType.EQUITY -> "🏢"
        com.ngas.smctrader.repository.InstrumentType.FUTURE -> "📅"
        com.ngas.smctrader.repository.InstrumentType.OPTION -> "📋"
        com.ngas.smctrader.repository.InstrumentType.COMMODITY -> "🛢️"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(0.dp)
            .background(
                color = if (isSelected) segmentColor.copy(alpha = 0.2f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            ),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFF2A2A2A) else Color(0xFF1E1E1E),
            contentColor = TradingColors.TextPrimary
        ),
        shape = RoundedCornerShape(12.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = typeIcon,
                    fontSize = 24.sp
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = instrument.symbol,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = instrument.segment.name,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = segmentColor
                        )
                        Text(
                            text = instrument.type.name,
                            fontSize = 11.sp,
                            color = TradingColors.TextSecondary
                        )
                        Text(
                            text = "Lot: ${instrument.lotSize}",
                            fontSize = 11.sp,
                            color = TradingColors.TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            )

            if (isSelected) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = segmentColor
                )
            }
        }
    }
}}
