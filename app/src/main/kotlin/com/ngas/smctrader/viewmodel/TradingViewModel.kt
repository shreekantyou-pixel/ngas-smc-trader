package com.ngas.smctrader.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ngas.smctrader.api.AngelOneApiClient
import com.ngas.smctrader.api.NSEApiClient
import com.ngas.smctrader.database.AppDatabase
import com.ngas.smctrader.manager.AlertManager
import com.ngas.smctrader.manager.SuspensionManager
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.Direction
import com.ngas.smctrader.model.Order
import com.ngas.smctrader.model.Position
import com.ngas.smctrader.model.SLType
import com.ngas.smctrader.model.TPType
import com.ngas.smctrader.model.TokenMapping
import com.ngas.smctrader.model.TradeSetup
import com.ngas.smctrader.repository.UnifiedMarketRepository
import com.ngas.smctrader.smc.CommentaryEngine
import com.ngas.smctrader.smc.SMCAnalysisResult
import com.ngas.smctrader.smc.SMCEngine
import com.ngas.smctrader.smc.TradeSignal
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.scopes.ActivityRetainedScoped
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@HiltViewModel
class TradingViewModel @Inject constructor(
    private val application: Application,
    private val repository: UnifiedMarketRepository,
    private val smcEngine: SMCEngine,
    private val commentaryEngine: CommentaryEngine,
    private val alertManager: AlertManager,
    private val suspensionManager: SuspensionManager
) : ViewModel() {

    private val TAG = "TradingViewModel"

    // UI State
    private val _quantity = MutableStateFlow(250) // Default 1 lot for NATGASMINI
    val quantityFlow = _quantity.asStateFlow()

    private val _slType = MutableStateFlow(SLType.STRUCTURE_BASED)
    val slTypeFlow = _slType.asStateFlow()

    private val _tpType = MutableStateFlow(TPType.RRR_BASED)
    val tpTypeFlow = _tpType.asStateFlow()

    private val _lastSignal = MutableStateFlow<TradeSignal?>(null)
    val lastSignalFlow = _lastSignal.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoadingFlow = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessageFlow = _errorMessage.asStateFlow()

    private val _showInstrumentSelector = MutableStateFlow(false)
    val showInstrumentSelectorFlow = _showInstrumentSelector.asStateFlow()

    // Expose repository flows
    val ltpFlow = repository.ltpFlow
    val candlesFlow = repository.candlesFlow
    val smcAnalysisFlow = repository.smcAnalysisFlow
    val openOrdersFlow = repository.openOrdersFlow
    val positionsFlow = repository.positionsFlow
    val dailyPnLFlow = repository.dailyPnLFlow
    val isPaperTradingFlow = repository.isPaperTradingFlow
    val selectedStrikeFlow = repository.selectedStrikeFlow
    val currentInstrumentFlow = repository.currentInstrumentFlow
    val availableInstrumentsFlow = repository.availableInstrumentsFlow
    val tradingStateFlow = repository.tradingStateFlow

    // Commentary & Prediction
    val commentaryFlow = commentaryEngine.currentCommentaryFlow
    val commentaryHistoryFlow = commentaryEngine.commentaryHistoryFlow
    val livePredictionFlow = commentaryEngine.livePredictionFlow

    init {
        suspensionManager.startMonitoring()
        startSMCAlertMonitoring()
        startAutoTradeMonitoring()
        startTrailingSLMonitoring()

        // Initialize repository
        viewModelScope.launch {
            _isLoading.value = true
            repository.initialize()
            _isLoading.value = false
        }
    }

    // ============================================================
    // TRADING ACTIONS
    // ============================================================

    fun placeBuyOrder() {
        val signal = _lastSignal.value?.copy(direction = Direction.LONG) ?: return
        executeTrade(signal)
    }

    fun placeSellOrder() {
        val signal = _lastSignal.value?.copy(direction = Direction.SHORT) ?: return
        executeTrade(signal)
    }

    private fun executeTrade(signal: TradeSignal) {
        if (suspensionManager.isSuspended()) {
            _errorMessage.value = "Trading suspended: ${suspensionManager.getSuspensionReason()}"
            alertManager.playErrorAlert("Trading suspended: ${suspensionManager.getSuspensionReason()}")
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null

            val result = repository.placeOrderWithSLTP(
                signal = signal,
                quantity = _quantity.value,
                slType = _slType.value,
                tpType = _tpType.value
            )

            result.onSuccess { orderId ->
                Log.i(TAG, "Order placed: $orderId")
                alertManager.playTradeAlert(
                    direction = if (signal.direction == Direction.LONG) "BUY" else "SELL",
                    entry = signal.entryPrice,
                    sl = signal.stopLoss,
                    tp = signal.takeProfit
                )
                refreshData()
            }.onFailure { e ->
                Log.e(TAG, "Order failed", e)
                _errorMessage.value = "Order failed: ${e.message}"
                alertManager.playErrorAlert(e.message ?: "Unknown error")
            }.finally {
                _isLoading.value = false
            }
        }
    }

    fun suspendTrading() {
        suspensionManager.suspendTrading("Manual suspension", 30)
        alertManager.playSuspensionAlert("Trading manually suspended for 30 minutes")
    }

    fun resumeTrading() {
        suspensionManager.resumeTrading()
        alertManager.playResumeAlert()
    }

    fun setQuantity(qty: Int) {
        _quantity.value = qty
    }

    fun setSLType(type: SLType) {
        _slType.value = type
    }

    fun setTPType(type: TPType) {
        _tpType.value = type
    }

    fun setPaperTrading(enabled: Boolean) {
        repository.setPaperTrading(enabled)
    }

    fun selectStrike(mapping: TokenMapping) {
        repository.selectStrike(mapping)
    }

    fun selectInstrument(instrument: com.ngas.smctrader.repository.MarketInstrument) {
        repository.setInstrument(instrument)
        _showInstrumentSelector.value = false
    }

    fun toggleInstrumentSelector() {
        _showInstrumentSelector.value = !_showInstrumentSelector.value
    }

    fun refreshData() {
        viewModelScope.launch {
            repository.refreshOrdersAndPositions()
            repository.loadOptionChain()
        }
    }

    fun squareOffAll() {
        viewModelScope.launch {
            _isLoading.value = true
            repository.squareOffAll().onSuccess { count ->
                Log.i(TAG, "Squared off $count positions")
                refreshData()
            }.onFailure { e ->
                _errorMessage.value = "Square off failed: ${e.message}"
            }.finally {
                _isLoading.value = false
            }
        }
    }

    // ============================================================
    // SMC ALERT MONITORING
    // ============================================================
    private fun startSMCAlertMonitoring() {
        viewModelScope.launch {
            smcAnalysisFlow.collect { analysis ->
                checkSMCAlerts(analysis)
            }
        }
    }

    private fun checkSMCAlerts(analysis: SMCAnalysisResult) {
        val currentPrice = ltpFlow.value
        if (currentPrice == 0.0) return

        // Check for new Order Blocks (FRESH strength)
        val freshOBs = analysis.orderBlocks.filter { it.strength == com.ngas.smctrader.smc.OBStrength.FRESH }
        for (ob in freshOBs) {
            val candlesSinceFormation = analysis.swingPoints.lastOrNull()?.index ?: 0
            if (candlesSinceFormation - ob.candleIndex <= 3) {
                alertManager.playOBAlert(ob.type, ob.midPrice)
            }
        }

        // Check for new CHoCH
        val latestCHoCH = analysis.chochs.lastOrNull()
        latestCHoCH?.let { choch ->
            val candlesSince = analysis.swingPoints.lastOrNull()?.index ?: 0
            if (candlesSince - choch.candleIndex <= 3) {
                alertManager.playCHoCHAlert(choch.type, choch.price)
            }
        }

        // Check for new CISD
        val latestCISD = analysis.cisds.lastOrNull()
        latestCISD?.let { cisd ->
            val candlesSince = analysis.swingPoints.lastOrNull()?.index ?: 0
            if (candlesSince - cisd.candleIndex <= 3) {
                alertManager.playCISDAlert(cisd.type, cisd.triggerPrice)
            }
        }

        // Check for new FVG
        val unfilledFVGs = analysis.fvgs.filter { !it.isFilled }
        for (fvg in unfilledFVGs) {
            val candlesSince = analysis.swingPoints.lastOrNull()?.index ?: 0
            if (candlesSince - fvg.candleIndex <= 3) {
                alertManager.playFVGAlert(fvg.type, fvg.top, fvg.bottom)
            }
        }
    }

    // ============================================================
    // AUTO-TRADE MONITORING (Paper trading only)
    // ============================================================
    private fun startAutoTradeMonitoring() {
        viewModelScope.launch {
            tradingStateFlow.collect { state ->
                if (!state.isPaperTrading) return@collect
                if (suspensionManager.isSuspended()) return@collect

                val signal = smcEngine.findTradeSetup(
                    analysis = state.analysis,
                    currentPrice = state.ltp,
                    currentCandleIndex = state.candles.size - 1
                )

                signal?.let {
                    _lastSignal.value = it
                    if (state.isPaperTrading) {
                        executeTrade(it)
                    }
                }
            }
        }
    }

    // ============================================================
    // TRAILING SL MONITORING
    // ============================================================
    private fun startTrailingSLMonitoring() {
        viewModelScope.launch {
            combine(ltpFlow, openOrdersFlow) { ltp, orders ->
                Pair(ltp, orders)
            }.collect { (ltp, orders) ->
                if (ltp == 0.0) return@collect

                for (order in orders) {
                    if (order.ordertype == "SL-M" && order.status == "OPEN") {
                        val direction = if (order.transactiontype == "BUY") Direction.LONG else Direction.SHORT
                        val newSL = smcEngine.trailStopLoss(ltp, order.triggerprice, direction, 5.0)

                        if (newSL != order.triggerprice) {
                            viewModelScope.launch {
                                repository.modifyOrderSL(order.orderid, newSL)
                            }
                        }
                    }
                }
            }
        }
    }

    // ============================================================
    // COMPUTED PROPERTIES FOR UI
    // ============================================================

    val currentPrice: Double
        get() = ltpFlow.value

    val currentPnL: Double
        get() = dailyPnLFlow.value

    val openPositionsCount: Int
        get() = positionsFlow.value.size

    val openOrdersCount: Int
        get() = openOrdersFlow.value.size

    val isSuspended: Boolean
        get() = suspensionManager.isSuspended()

    val suspensionReason: String
        get() = suspensionManager.getSuspensionReason()

    val suspensionRemainingMinutes: Int
        get() = suspensionManager.getRemainingSuspensionMinutes()

    val consecutiveLosses: Int
        get() = suspensionManager.getConsecutiveLosses()

    val currentTrend: String
        get() = smcAnalysisFlow.value.currentTrend.name

    val freshBullishOBs: List<com.ngas.smctrader.smc.OrderBlock>
        get() = smcAnalysisFlow.value.orderBlocks.filter {
            it.type == com.ngas.smctrader.smc.OBType.BULLISH_OB &&
            it.strength == com.ngas.smctrader.smc.OBStrength.FRESH &&
            !it.isMitigated
        }

    val freshBearishOBs: List<com.ngas.smctrader.smc.OrderBlock>
        get() = smcAnalysisFlow.value.orderBlocks.filter {
            it.type == com.ngas.smctrader.smc.OBType.BEARISH_OB &&
            it.strength == com.ngas.smctrader.smc.OBStrength.FRESH &&
            !it.isMitigated
        }

    val unfilledBullishFVGs: List<com.ngas.smctrader.smc.FVG>
        get() = smcAnalysisFlow.value.fvgs.filter {
            it.type == com.ngas.smctrader.smc.FVGType.BULLISH_FVG && !it.isFilled
        }

    val unfilledBearishFVGs: List<com.ngas.smctrader.smc.FVG>
        get() = smcAnalysisFlow.value.fvgs.filter {
            it.type == com.ngas.smctrader.smc.FVGType.BEARISH_FVG && !it.isFilled
        }

    val latestCHoCH: com.ngas.smctrader.smc.CHoCH?
        get() = smcAnalysisFlow.value.chochs.lastOrNull()

    val latestCISD: com.ngas.smctrader.smc.CISD?
        get() = smcAnalysisFlow.value.cisds.lastOrNull()

    // ============================================================
    // COMMENTARY HELPERS
    // ============================================================
    fun getRecentCommentary(limit: Int = 20): List<com.ngas.smctrader.smc.CommentaryEngine.Commentary> {
        return commentaryEngine.getRecentCommentary(limit)
    }

    fun getLatestPrediction(): com.ngas.smctrader.smc.CommentaryEngine.LivePrediction? {
        return livePredictionFlow.value
    }

    override fun onCleared() {
        super.onCleared()
        suspensionManager.stopMonitoring()
        alertManager.release()
    }
}