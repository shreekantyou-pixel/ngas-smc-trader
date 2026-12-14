package com.ngas.smctrader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.ngas.smctrader.repository.MarketInstrument
import com.ngas.smctrader.smc.CommentaryEngine
import com.ngas.smctrader.ui.chart.SMCChart
import com.ngas.smctrader.ui.components.CommentaryPanel
import com.ngas.smctrader.ui.components.InstrumentSelector
import com.ngas.smctrader.ui.components.LivePredictionCard
import com.ngas.smctrader.ui.components.TradingPanel
import com.ngas.smctrader.ui.theme.Theme
import com.ngas.smctrader.ui.theme.TradingColors
import com.ngas.smctrader.viewmodel.TradingViewModel

@Composable
fun MainScreen(viewModel: TradingViewModel) {
    var showInstrumentSelector by remember { mutableStateOf(false) }
    var showCommentary by remember { mutableStateOf(true) }

    // Collect state
    val tradingState by viewModel.tradingStateFlow.collectAsStateWithLifecycle()
    val commentaryHistory by viewModel.commentaryHistoryFlow.collectAsStateWithLifecycle()
    val livePrediction by viewModel.livePredictionFlow.collectAsStateWithLifecycle()

    val currentInstrument = tradingState.currentInstrument
    val ltp = tradingState.ltp
    val candles = tradingState.candles
    val analysis = tradingState.analysis
    val dailyPnL = tradingState.dailyPnL
    val isPaperTrading = tradingState.isPaperTrading
    val isSuspended = tradingState.isSuspended
    val suspensionReason = tradingState.suspensionReason
    val suspensionRemainingMinutes = tradingState.suspensionRemainingMinutes
    val quantity = tradingState.quantity
    val slType = tradingState.slType
    val tpType = tradingState.tpType

    val predictedSL = livePrediction?.stopLoss
    val predictedTP = livePrediction?.targets?.firstOrNull()
    val predictedDirection = livePrediction?.direction

    Theme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = currentInstrument.symbol,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                // Segment badge
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                        .background(
                                            color = when (currentInstrument.segment) {
                                                com.ngas.smctrader.repository.MarketSegment.NSE -> Color(0xFF2196F3)
                                                com.ngas.smctrader.repository.MarketSegment.MCX -> Color(0xFFFF9800)
                                            },
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = currentInstrument.segment.name,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }

                            // Right side actions
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // LTP Display
                                Box(
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .background(
                                            color = Color(0xFF2A2A2A),
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "₹",
                                            fontSize = 14.sp,
                                            color = TradingColors.TextSecondary
                                        )
                                        Text(
                                            text = String.format("%.2f", ltp),
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TradingColors.TextPrimary,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }

                                // Instrument Selector
                                IconButton(onClick = { showInstrumentSelector = true }) {
                                    Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Filled.SwapHoriz,
                                        contentDescription = "Change instrument",
                                        tint = TradingColors.TextPrimary
                                    )
                                }

                                // Commentary Toggle
                                IconButton(onClick = { showCommentary = !showCommentary }) {
                                    Icon(
                                        imageVector = if (showCommentary)
                                            androidx.compose.material.icons.Icons.Filled.Chat
                                        else
                                            androidx.compose.material.icons.Icons.Filled.ChatOutline,
                                        contentDescription = "Toggle commentary",
                                        tint = if (showCommentary) TradingColors.BullishGreen else TradingColors.TextSecondary
                                    )
                                }

                                // Connection Status
                                Box(
                                    modifier = Modifier.size(12.dp)
                                    .background(
                                        color = if (viewModel.currentPrice > 0) TradingColors.BullishGreen else TradingColors.BearishRed,
                                        shape = androidx.compose.foundation.shape.CircleShape
                                    )
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF121212),
                        titleContentColor = TradingColors.TextPrimary
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(Color.Black)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    // Chart Section (Top 60%)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.55f)
                    ) {
                        SMCChart(
                            modifier = Modifier.fillMaxSize(),
                            candles = candles,
                            fvgs = analysis.fvgs,
                            ifvgs = analysis.ifvgs,
                            chochs = analysis.chochs,
                            cisds = analysis.cisds,
                            orderBlocks = analysis.orderBlocks,
                            swingPoints = analysis.swingPoints,
                            currentPrice = ltp,
                            onPriceClick = { price ->
                                // Could show price alert dialog here
                            }
                        )
                    }

                    // Live Prediction Card
                    LivePredictionCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        prediction = livePrediction
                    )

                    // Bottom Section - Trading Panel + Commentary
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.45f)
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Trading Panel (Left - 55%)
                        Box(
                            modifier = Modifier
                                .width(0.55f)
                                .fillMaxHeight()
                        ) {
                            TradingPanel(
                                modifier = Modifier.fillMaxSize(),
                                currentPrice = ltp,
                                ltp = ltp,
                                dailyPnL = dailyPnL,
                                isPaperTrading = isPaperTrading,
                                isSuspended = isSuspended,
                                suspensionReason = suspensionReason,
                                suspensionRemainingMinutes = suspensionRemainingMinutes,
                                quantity = quantity,
                                onQuantityChange = viewModel::setQuantity,
                                slType = slType,
                                onSLTypeChange = viewModel::setSLType,
                                tpType = tpType,
                                onTPTypeChange = viewModel::setTPType,
                                onBuyClick = viewModel::placeBuyOrder,
                                onSellClick = viewModel::placeSellOrder,
                                onSuspendClick = viewModel::suspendTrading,
                                onResumeClick = viewModel::resumeTrading,
                                onSquareOffClick = viewModel::squareOffAll,
                                onTogglePaperClick = viewModel::setPaperTrading,
                                predictedSL = predictedSL,
                                predictedTP = predictedTP,
                                predictedDirection = predictedDirection
                            )
                        }

                        // Commentary Panel (Right - 45%)
                        if (showCommentary) {
                            Box(
                                modifier = Modifier
                                    .width(0.45f)
                                    .fillMaxHeight()
                            ) {
                                CommentaryPanel(
                                    modifier = Modifier.fillMaxSize(),
                                    commentaries = commentaryHistory,
                                    onClear = { /* viewModel.clearCommentary() */ }
                                )
                            }
                        }
                    }
                }

                // Instrument Selector Overlay
                if (showInstrumentSelector) {
                    InstrumentSelector(
                        instruments = viewModel.availableInstruments,
                        currentInstrument = currentInstrument,
                        onSelect = { instrument ->
                            viewModel.selectInstrument(instrument)
                            showInstrumentSelector = false
                        },
                        onDismiss = { showInstrumentSelector = false }
                    )
                }
            }
        }
    }
}