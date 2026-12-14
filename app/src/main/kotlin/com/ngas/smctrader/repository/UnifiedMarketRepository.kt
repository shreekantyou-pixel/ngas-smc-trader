package com.ngas.smctrader.repository

import android.util.Log
import com.ngas.smctrader.api.AngelOneApiClient
import com.ngas.smctrader.api.NSEApiClient
import com.ngas.smctrader.database.AppDatabase
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.LiveFeed
import com.ngas.smctrader.model.Order
import com.ngas.smctrader.model.Position
import com.ngas.smctrader.model.TokenMapping
import com.ngas.smctrader.model.TradeSetup
import com.ngas.smctrader.smc.CommentaryEngine
import com.ngas.smctrader.smc.SMCAnalysisResult
import com.ngas.smctrader.smc.SMCEngine
import com.ngas.smctrader.smc.TradeSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class MarketSegment {
    NSE, MCX
}

enum class InstrumentType {
    INDEX, EQUITY, FUTURE, OPTION, COMMODITY
}

data class MarketInstrument(
    val symbol: String,
    val token: String,
    val exchange: String,
    val segment: MarketSegment,
    val type: InstrumentType,
    val lotSize: Int = 1,
    val strike: Double = 0.0,
    val optionType: String = "", // CE/PE
    val expiry: String = ""
)

class UnifiedMarketRepository(
    private val angelClient: AngelOneApiClient,
    private val nseClient: NSEApiClient,
    private val database: AppDatabase,
    private val smcEngine: SMCEngine,
    private val commentaryEngine: CommentaryEngine
) {

    private val TAG = "UnifiedMarketRepo"

    // Current selected instrument
    private var currentInstrument: MarketInstrument = MarketInstrument(
        symbol = "NIFTY 50",
        token = NSEApiClient.NIFTY_50_TOKEN,
        exchange = "NSE",
        segment = MarketSegment.NSE,
        type = InstrumentType.INDEX,
        lotSize = 50
    )

    // State flows
    private val _ltp = MutableStateFlow(0.0)
    val ltpFlow = _ltp.asStateFlow()

    private val _candles = MutableStateFlow<List<Candle>>(emptyList())
    val candlesFlow = _candles.asStateFlow()

    private val _smcAnalysis = MutableStateFlow<SMCAnalysisResult>(SMCAnalysisResult())
    val smcAnalysisFlow = _smcAnalysis.asStateFlow()

    private val _openOrders = MutableStateFlow<List<Order>>(emptyList())
    val openOrdersFlow = _openOrders.asStateFlow()

    private val _positions = MutableStateFlow<List<Position>>(emptyList())
    val positionsFlow = _positions.asStateFlow()

    private val _dailyPnL = MutableStateFlow(0.0)
    val dailyPnLFlow = _dailyPnL.asStateFlow()

    private val _isPaperTrading = MutableStateFlow(true)
    val isPaperTradingFlow = _isPaperTrading.asStateFlow()

    private val _selectedStrike = MutableStateFlow<TokenMapping?>(null)
    val selectedStrikeFlow = _selectedStrike.asStateFlow()

    private val _availableInstruments = MutableStateFlow<List<MarketInstrument>>(getDefaultInstruments())
    val availableInstrumentsFlow = _availableInstruments.asStateFlow()

    private val _currentInstrumentFlow = MutableStateFlow(currentInstrument)
    val currentInstrumentFlow = _currentInstrumentFlow.asStateFlow()

    // Commentary & Prediction flows
    val commentaryFlow = commentaryEngine.currentCommentaryFlow
    val commentaryHistoryFlow = commentaryEngine.commentaryHistoryFlow
    val livePredictionFlow = commentaryEngine.livePredictionFlow

    // Combined trading state
    val tradingStateFlow = combine(
        ltpFlow,
        candlesFlow,
        smcAnalysisFlow,
        openOrdersFlow,
        positionsFlow,
        dailyPnLFlow,
        isPaperTradingFlow,
        selectedStrikeFlow,
        currentInstrumentFlow
    ) { ltp, candles, analysis, orders, positions, dailyPnL, isPaper, strike, instrument ->
        UnifiedTradingState(
            ltp = ltp,
            candles = candles,
            analysis = analysis,
            openOrders = orders,
            positions = positions,
            dailyPnL = dailyPnL,
            isPaperTrading = isPaper,
            selectedStrike = strike,
            currentInstrument = instrument
        )
    }.distinctUntilChanged()

    data class UnifiedTradingState(
        val ltp: Double,
        val candles: List<Candle>,
        val analysis: SMCAnalysisResult,
        val openOrders: List<Order>,
        val positions: List<Position>,
        val dailyPnL: Double,
        val isPaperTrading: Boolean,
        val selectedStrike: TokenMapping?,
        val currentInstrument: MarketInstrument
    )

    // ============================================================
    // INITIALIZATION
    // ============================================================
    suspend fun initialize() {
        loadHistoricalCandles()
        startLiveData()
        refreshOrdersAndPositions()
        loadDailyPnL()
        loadOptionChain()
    }

    // ============================================================
    // INSTRUMENT MANAGEMENT
    // ============================================================
    fun setInstrument(instrument: MarketInstrument) {
        currentInstrument = instrument
        _currentInstrumentFlow.value = instrument
        _ltp.value = 0.0
        _candles.value = emptyList()
        _smcAnalysis.value = SMCAnalysisResult()
        commentaryEngine.clearHistory()

        loadHistoricalCandles()
        startLiveData()

        if (instrument.type == InstrumentType.OPTION || instrument.segment == MarketSegment.NSE) {
            loadOptionChain()
        }
    }

    private fun getDefaultInstruments(): List<MarketInstrument> {
        return listOf(
            // NSE Indices
            MarketInstrument("NIFTY 50", NSEApiClient.NIFTY_50_TOKEN, "NSE", MarketSegment.NSE, InstrumentType.INDEX, 50),
            MarketInstrument("BANK NIFTY", NSEApiClient.BANKNIFTY_TOKEN, "NSE", MarketSegment.NSE, InstrumentType.INDEX, 15),
            MarketInstrument("FINNIFTY", NSEApiClient.FINNIFTY_TOKEN, "NSE", MarketSegment.NSE, InstrumentType.INDEX, 40),
            MarketInstrument("MIDCP NIFTY", NSEApiClient.MIDCPNIFTY_TOKEN, "NSE", MarketSegment.NSE, InstrumentType.INDEX, 75),

            // MCX Commodities
            MarketInstrument("NATGASMINI", "250842", "MCX", MarketSegment.MCX, InstrumentType.COMMODITY, 250),
            MarketInstrument("CRUDEOIL", "250843", "MCX", MarketSegment.MCX, InstrumentType.COMMODITY, 100),
            MarketInstrument("GOLD", "250844", "MCX", MarketSegment.MCX, InstrumentType.COMMODITY, 100),
            MarketInstrument("SILVER", "250845", "MCX", MarketSegment.MCX, InstrumentType.COMMODITY, 30),
        )
    }

    // ============================================================
    // MARKET DATA
    // ============================================================
    private suspend fun loadHistoricalCandles() {
        val endDate = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("IST")
        }.format(Date())

        val startDate = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("IST")
        }.format(Date(System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000))

        val result = when (currentInstrument.segment) {
            MarketSegment.NSE -> {
                nseClient.getHistoricalCandles(
                    symbol = currentInstrument.symbol,
                    interval = "5minute",
                    days = 7
                )
            }
            MarketSegment.MCX -> {
                angelClient.getHistoricalCandles(
                    exchange = currentInstrument.exchange,
                    symbolToken = currentInstrument.token,
                    interval = "5minute",
                    fromDate = startDate,
                    toDate = endDate
                )
            }
        }

        result.onSuccess { candles ->
            _candles.value = candles
            runSMCAnalysis(candles)
            cacheCandles(candles)
        }.onFailure { e ->
            Log.e(TAG, "Failed to load candles for ${currentInstrument.symbol}", e)
            loadCachedCandles()
        }
    }

    private fun startLiveData() {
        when (currentInstrument.segment) {
            MarketSegment.NSE -> {
                // NSE: Use polling (no public WebSocket)
                val symbols = mutableListOf(currentInstrument.token)
                _selectedStrike.value?.let { strike ->
                    symbols.add(strike.token)
                }
                nseClient.startLivePolling(symbols, 3000)

                // Collect NSE live feed
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    nseClient.liveFeedFlow.collect { feed ->
                        handleLiveFeed(feed)
                    }
                }
            }
            MarketSegment.MCX -> {
                // MCX: Use Angel One WebSocket
                val tokens = mutableListOf(currentInstrument.token)
                _selectedStrike.value?.let { strike ->
                    tokens.add(strike.token)
                }
                angelClient.connectWebSocket(tokens)

                // Collect Angel One live feed
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    angelClient.liveFeedFlow.collect { feed ->
                        handleLiveFeed(feed)
                    }
                }
            }
        }
    }

    private fun handleLiveFeed(feed: LiveFeed) {
        // Update LTP for main instrument
        if (feed.token == currentInstrument.token) {
            val oldLtp = _ltp.value
            _ltp.value = feed.ltp

            // Trigger commentary on price update
            commentaryEngine.onPriceUpdate(feed.ltp, _smcAnalysis.value, _candles.value)
        }

        // Update candles
        val currentCandles = _candles.value.toMutableList()
        if (currentCandles.isNotEmpty()) {
            val lastCandle = currentCandles.last()
            val candleTimeframe = 5 * 60 * 1000 // 5 minutes
            val candleStart = (feed.timestamp / candleTimeframe) * candleTimeframe

            if (feed.timestamp >= lastCandle.timestamp + candleTimeframe) {
                // New candle formed
                val newCandle = feed.toCandle()
                currentCandles.add(newCandle)
                if (currentCandles.size > 500) currentCandles.removeAt(0)
                _candles.value = currentCandles

                // Run SMC analysis on new candle
                runSMCAnalysis(currentCandles)

                // Trigger commentary on new candle
                commentaryEngine.onNewCandle(currentCandles, _smcAnalysis.value, feed.ltp)

            } else {
                // Update current candle
                val updatedCandle = Candle(
                    timestamp = lastCandle.timestamp,
                    open = lastCandle.open,
                    high = maxOf(lastCandle.high, feed.ltp),
                    low = minOf(lastCandle.low, feed.ltp),
                    close = feed.ltp,
                    volume = lastCandle.volume + feed.ltq.toLong(),
                    timeframe = lastCandle.timeframe
                )
                currentCandles[currentCandles.lastIndex] = updatedCandle
                _candles.value = currentCandles
            }
        } else if (currentCandles.isEmpty()) {
            // First candle
            val newCandle = feed.toCandle()
            currentCandles.add(newCandle)
            _candles.value = currentCandles
        }
    }

    private suspend fun cacheCandles(candles: List<Candle>) {
        withContext(Dispatchers.IO) {
            candles.forEach { candle ->
                database.candleDao().insert(
                    com.ngas.smctrader.database.CandleEntity(
                        symbolToken = currentInstrument.token,
                        timestamp = candle.timestamp,
                        open = candle.open,
                        high = candle.high,
                        low = candle.low,
                        close = candle.close,
                        volume = candle.volume,
                        timeframe = candle.timeframe
                    )
                )
            }
        }
    }

    private suspend fun loadCachedCandles() {
        withContext(Dispatchers.IO) {
            val entities = database.candleDao().getRecent(currentInstrument.token, "5m", 500)
            val candles = entities.reversed().map { entity ->
                Candle(
                    timestamp = entity.timestamp,
                    open = entity.open,
                    high = entity.high,
                    low = entity.low,
                    close = entity.close,
                    volume = entity.volume,
                    timeframe = entity.timeframe
                )
            }
            _candles.value = candles
            runSMCAnalysis(candles)
        }
    }

    // ============================================================
    // SMC ANALYSIS
    // ============================================================
    private fun runSMCAnalysis(candles: List<Candle>) {
        kotlinx.coroutines.CoroutineScope(Dispatchers.Default).launch {
            val analysis = smcEngine.analyze(candles)
            _smcAnalysis.value = analysis
            cacheAnalysis(analysis)
        }
    }

    private suspend fun cacheAnalysis(analysis: SMCAnalysisResult) {
        withContext(Dispatchers.IO) {
            database.smcAnalysisDao().insert(
                com.ngas.smctrader.database.SMCAnalysisEntity(
                    symbolToken = currentInstrument.token,
                    timestamp = System.currentTimeMillis(),
                    fvgsJson = database.converters.fromFVGList(analysis.fvgs),
                    ifvgsJson = database.converters.fromIFVGList(analysis.ifvgs),
                    chochsJson = database.converters.fromCHoCHList(analysis.chochs),
                    cisdsJson = database.converters.fromCISDList(analysis.cisds),
                    orderBlocksJson = database.converters.fromOrderBlockList(analysis.orderBlocks),
                    swingPointsJson = database.converters.fromSwingPointList(analysis.swingPoints),
                    currentTrend = analysis.currentTrend.name
                )
            )
        }
    }

    // ============================================================
    // ORDER & POSITION MANAGEMENT (Angel One only for now)
    // ============================================================
    suspend fun refreshOrdersAndPositions() {
        if (currentInstrument.segment == MarketSegment.MCX) {
            val ordersResult = angelClient.getOrderBook()
            val positionsResult = angelClient.getPositions()

            ordersResult.onSuccess { orders ->
                _openOrders.value = orders.filter { it.status == "OPEN" || it.status == "PARTIAL" }
                cacheOrders(orders)
            }

            positionsResult.onSuccess { positions ->
                _positions.value = positions.filter { it.netqty != 0 }
                cachePositions(positions)
                calculateDailyPnL(positions)
            }
        } else {
            // NSE positions - would need different broker integration
            _openOrders.value = emptyList()
            _positions.value = emptyList()
        }
    }

    private suspend fun cacheOrders(orders: List<Order>) {
        withContext(Dispatchers.IO) {
            val entities = orders.map { order ->
                com.ngas.smctrader.database.OrderEntity(
                    orderId = order.orderid,
                    tradingSymbol = order.tradingsymbol,
                    symbolToken = order.symboltoken,
                    transactionType = order.transactiontype,
                    exchange = order.exchange,
                    orderType = order.ordertype,
                    productType = order.producttype,
                    duration = order.duration,
                    price = order.price,
                    triggerPrice = order.triggerprice,
                    quantity = order.quantity,
                    disclosedQuantity = order.disclosedquantity,
                    squareOff = order.squareoff,
                    stopLoss = order.stoploss,
                    status = order.status,
                    statusMessage = order.statusmessage,
                    averagePrice = order.averageprice,
                    filledQuantity = order.filledquantity,
                    pendingQuantity = order.pendingquantity,
                    orderDate = order.orderdate,
                    orderTime = order.ordertime,
                    variety = order.variety
                )
            }
            database.orderDao().insertAll(entities)
        }
    }

    private suspend fun cachePositions(positions: List<Position>) {
        withContext(Dispatchers.IO) {
            val entities = positions.map { pos ->
                com.ngas.smctrader.database.PositionEntity(
                    tradingSymbol = pos.tradingsymbol,
                    symbolToken = pos.symboltoken,
                    exchange = pos.exchange,
                    productType = pos.producttype,
                    netQty = pos.netqty,
                    buyQty = pos.buyqty,
                    sellQty = pos.sellqty,
                    buyAmount = pos.buyamount,
                    sellAmount = pos.sellamount,
                    ltp = pos.ltp,
                    pnl = pos.pnl,
                    unrealisedPnL = pos.unrealisedpnl,
                    realisedPnL = pos.realisedpnl
                )
            }
            database.positionDao().insertAll(entities)
        }
    }

    private fun calculateDailyPnL(positions: List<Position>) {
        val totalPnL = positions.sumOf { it.pnl }
        _dailyPnL.value = totalPnL
    }

    private suspend fun loadDailyPnL() {
        withContext(Dispatchers.IO) {
            val todayStart = getTodayStartTimestamp()
            val totalPnL = database.tradeHistoryDao().getTotalPnL(todayStart, System.currentTimeMillis()) ?: 0.0
            _dailyPnL.value = totalPnL
        }
    }

    // ============================================================
    // TRADING OPERATIONS (MCX via Angel One)
    // ============================================================
    suspend fun placeOrderWithSLTP(
        signal: TradeSignal,
        quantity: Int,
        slType: com.ngas.smctrader.model.SLType = com.ngas.smctrader.model.SLType.STRUCTURE_BASED,
        tpType: com.ngas.smctrader.model.TPType = com.ngas.smctrader.model.TPType.RRR_BASED
    ): Result<String> {

        val token = _selectedStrike.value?.token ?: currentInstrument.token
        val symbol = _selectedStrike.value?.symbol ?: currentInstrument.symbol
        val exchange = _selectedStrike.value?.exchange ?: currentInstrument.exchange

        val setup = smcEngine.calculateSLTP(
            entryPrice = signal.entryPrice,
            direction = signal.direction,
            candles = _candles.value,
            orderBlocks = _smcAnalysis.value.orderBlocks,
            fvgs = _smcAnalysis.value.fvgs,
            slType = slType,
            tpType = tpType
        ).apply {
            this.symbol = symbol
            this.token = token
        }

        return if (_isPaperTrading.value) {
            placePaperOrder(setup, quantity)
        } else if (currentInstrument.segment == MarketSegment.MCX) {
            placeRealOrder(setup, quantity)
        } else {
            Result.failure(Exception("Live trading only supported for MCX via Angel One. Use paper trading for NSE."))
        }
    }

    private suspend fun placePaperOrder(setup: TradeSetup, quantity: Int): Result<String> {
        val orderId = "PAPER_${System.currentTimeMillis()}"
        val direction = if (setup.direction == com.ngas.smctrader.model.Direction.LONG) "BUY" else "SELL"
        val oppositeDirection = if (direction == "BUY") "SELL" else "BUY"

        val order = Order(
            orderid = orderId,
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = direction,
            exchange = currentInstrument.exchange,
            ordertype = "MARKET",
            producttype = "CARRYFORWARD",
            duration = "DAY",
            price = setup.entryPrice,
            triggerprice = setup.stopLoss,
            quantity = quantity,
            disclosedquantity = 0,
            squareoff = setup.takeProfit,
            stoploss = setup.stopLoss,
            status = "OPEN",
            statusmessage = "Paper order placed",
            averageprice = setup.entryPrice,
            filledquantity = quantity,
            pendingquantity = 0,
            orderdate = getCurrentDate(),
            ordertime = getCurrentTime(),
            variety = "NORMAL"
        )

        _openOrders.update { it + order }
        return Result.success(orderId)
    }

    private suspend fun placeRealOrder(setup: TradeSetup, quantity: Int): Result<String> {
        val direction = if (setup.direction == com.ngas.smctrader.model.Direction.LONG) "BUY" else "SELL"
        val oppositeDirection = if (direction == "BUY") "SELL" else "BUY"

        // 1. Main market order
        val mainOrderRequest = com.ngas.smctrader.api.PlaceOrderRequest(
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = direction,
            ordertype = "MARKET",
            quantity = quantity
        )

        val mainResult = angelClient.placeOrder(mainOrderRequest)
        if (mainResult.isFailure) return mainResult.map { "" }

        val mainOrderId = mainResult.getOrThrow().orderid

        // 2. SL-M order
        val slOrderRequest = com.ngas.smctrader.api.PlaceOrderRequest(
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = oppositeDirection,
            ordertype = "SL-M",
            triggerprice = setup.stopLoss,
            quantity = quantity
        )
        angelClient.placeOrder(slOrderRequest)

        // 3. TP Limit order
        val tpOrderRequest = com.ngas.smctrader.api.PlaceOrderRequest(
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = oppositeDirection,
            ordertype = "LIMIT",
            price = setup.takeProfit,
            quantity = quantity
        )
        angelClient.placeOrder(tpOrderRequest)

        refreshOrdersAndPositions()
        return Result.success(mainOrderId)
    }

    suspend fun modifyOrderSL(orderId: String, newSL: Double): Result<Boolean> {
        val order = _openOrders.value.find { it.orderid == orderId }
        return if (order != null) {
            val request = com.ngas.smctrader.api.ModifyOrderRequest(
                variety = order.variety,
                orderid = orderId,
                ordertype = "SL-M",
                producttype = order.producttype,
                duration = order.duration,
                price = 0.0,
                quantity = order.quantity,
                triggerprice = newSL
            )
            angelClient.modifyOrder(request).map { true }
        } else {
            Result.failure(Exception("Order not found"))
        }
    }

    suspend fun cancelOrder(orderId: String): Result<Boolean> {
        val order = _openOrders.value.find { it.orderid == orderId }
        return if (order != null) {
            angelClient.cancelOrder(order.variety, orderId)
        } else {
            Result.failure(Exception("Order not found"))
        }
    }

    suspend fun squareOffAll(): Result<Int> {
        var count = 0
        for (position in _positions.value) {
            if (position.netqty != 0) {
                val direction = if (position.netqty > 0) "SELL" else "BUY"
                val quantity = abs(position.netqty)

                val request = com.ngas.smctrader.api.PlaceOrderRequest(
                    tradingsymbol = position.tradingsymbol,
                    symboltoken = position.symboltoken,
                    transactiontype = direction,
                    ordertype = "MARKET",
                    quantity = quantity
                )

                angelClient.placeOrder(request).onSuccess {
                    count++
                }
            }
        }

        for (order in _openOrders.value) {
            if (order.status == "OPEN" || order.status == "PARTIAL") {
                angelClient.cancelOrder(order.variety, order.orderid)
            }
        }

        refreshOrdersAndPositions()
        return Result.success(count)
    }

    // ============================================================
    // OPTION CHAIN
    // ============================================================
    suspend fun loadOptionChain(): Result<List<TokenMapping>> {
        return when (currentInstrument.segment) {
            MarketSegment.NSE -> {
                nseClient.getOptionChain(currentInstrument.symbol.replace(" ", ""))
                    .onSuccess { mappings ->
                        // Auto-select ATM
                        val ltp = _ltp.value
                        if (ltp > 0) {
                            val atmStrike = mappings.minByOrNull { abs(it.strike - ltp) }
                            atmStrike?.let { _selectedStrike.value = it }
                        }
                    }
            }
            MarketSegment.MCX -> {
                angelClient.getOptionChain(currentInstrument.exchange, currentInstrument.token, currentInstrument.expiry)
                    .onSuccess { mappings ->
                        val ltp = _ltp.value
                        if (ltp > 0) {
                            val atmStrike = mappings.minByOrNull { abs(it.strike - ltp) }
                            atmStrike?.let { _selectedStrike.value = it }
                        }
                    }
            }
        }
    }

    fun selectStrike(mapping: TokenMapping) {
        _selectedStrike.value = mapping
        // Reconnect live data with new token
        when (currentInstrument.segment) {
            MarketSegment.NSE -> {
                val symbols = mutableListOf(currentInstrument.token, mapping.token)
                nseClient.startLivePolling(symbols, 3000)
            }
            MarketSegment.MCX -> {
                val tokens = mutableListOf(currentInstrument.token, mapping.token)
                angelClient.connectWebSocket(tokens)
            }
        }
    }

    // ============================================================
    // PAPER TRADING MODE
    // ============================================================
    fun setPaperTrading(enabled: Boolean) {
        _isPaperTrading.value = enabled
    }

    // ============================================================
    // UTILITY
    // ============================================================
    private fun getCurrentDate(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun getCurrentTime(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    }

    private fun getTodayStartTimestamp(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}