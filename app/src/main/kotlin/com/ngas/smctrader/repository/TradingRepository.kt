package com.ngas.smctrader.repository

import com.ngas.smctrader.api.AngelOneApiClient
import com.ngas.smctrader.database.AppDatabase
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.LiveFeed
import com.ngas.smctrader.model.Order
import com.ngas.smctrader.model.Position
import com.ngas.smctrader.model.SessionToken
import com.ngas.smctrader.model.TokenMapping
import com.ngas.smctrader.model.TradeSetup
import com.ngas.smctrader.smc.SMCAnalysisResult
import com.ngas.smctrader.smc.SMCEngine
import com.ngas.smctrader.smc.TradeSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class TradingRepository(
    private val apiClient: AngelOneApiClient,
    private val database: AppDatabase,
    private val smcEngine: SMCEngine
) {

    // Current trading instrument
    private var currentSymbolToken = "250842" // NATGASMINI token (example)
    private var currentExchange = "MCX"
    private var currentSymbol = "NATGASMINI"
    private var currentExpiry = "23DEC26" // Example: 23-Dec-2026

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

    // Combined flow for UI
    val tradingStateFlow = combine(
        ltpFlow,
        candlesFlow,
        smcAnalysisFlow,
        openOrdersFlow,
        positionsFlow,
        dailyPnLFlow,
        isPaperTradingFlow,
        selectedStrikeFlow
    ) { ltp, candles, analysis, orders, positions, dailyPnL, isPaper, strike ->
        TradingState(
            ltp = ltp,
            candles = candles,
            analysis = analysis,
            openOrders = orders,
            positions = positions,
            dailyPnL = dailyPnL,
            isPaperTrading = isPaper,
            selectedStrike = strike
        )
    }.distinctUntilChanged()

    data class TradingState(
        val ltp: Double,
        val candles: List<Candle>,
        val analysis: SMCAnalysisResult,
        val openOrders: List<Order>,
        val positions: List<Position>,
        val dailyPnL: Double,
        val isPaperTrading: Boolean,
        val selectedStrike: TokenMapping?
    )

    // ============================================================
    // INITIALIZATION
    // ============================================================
    suspend fun initialize() {
        // Load historical candles
        await loadHistoricalCandles()

        // Start WebSocket for live data
        startLiveData()

        // Load open orders and positions
        refreshOrdersAndPositions()

        // Load daily PnL
        loadDailyPnL()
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
        }.format(Date(System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000)) // 7 days ago

        val result = apiClient.getHistoricalCandles(
            exchange = currentExchange,
            symbolToken = currentSymbolToken,
            interval = "5minute",
            fromDate = startDate,
            toDate = endDate
        )

        result.onSuccess { candles ->
            _candles.value = candles
            runSMCAnalysis(candles)
            // Cache in database
            cacheCandles(candles)
        }.onFailure { e ->
            // Try loading from database
            loadCachedCandles()
        }
    }

    private fun startLiveData() {
        // Subscribe to main token + option tokens
        val tokens = mutableListOf(currentSymbolToken)
        _selectedStrike.value?.let { strike ->
            tokens.add(strike.token)
        }

        apiClient.connectWebSocket(tokens)

        // Collect live feed
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            apiClient.liveFeedFlow.collect { feed ->
                handleLiveFeed(feed)
            }
        }
    }

    private fun handleLiveFeed(feed: LiveFeed) {
        // Update LTP
        if (feed.token == currentSymbolToken) {
            _ltp.value = feed.ltp
        }

        // Update candles
        val currentCandles = _candles.value.toMutableList()
        if (currentCandles.isNotEmpty()) {
            val lastCandle = currentCandles.last()
            val candleTimeframe = 5 * 60 * 1000 // 5 minutes in ms
            val candleStart = (feed.timestamp / candleTimeframe) * candleTimeframe

            if (feed.timestamp >= lastCandle.timestamp + candleTimeframe) {
                // New candle
                val newCandle = feed.toCandle()
                currentCandles.add(newCandle)
                if (currentCandles.size > 500) currentCandles.removeAt(0)
                _candles.value = currentCandles
                runSMCAnalysis(currentCandles)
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
        }
    }

    private suspend fun cacheCandles(candles: List<Candle>) {
        withContext(Dispatchers.IO) {
            val entities = candles.map { candle ->
                database.candleDao().insert(
                    com.ngas.smctrader.database.CandleEntity(
                        symbolToken = currentSymbolToken,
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
            val entities = database.candleDao().getRecent(currentSymbolToken, "5m", 500)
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

            // Cache analysis
            cacheAnalysis(analysis)
        }
    }

    private suspend fun cacheAnalysis(analysis: SMCAnalysisResult) {
        withContext(Dispatchers.IO) {
            database.smcAnalysisDao().insert(
                com.ngas.smctrader.database.SMCAnalysisEntity(
                    symbolToken = currentSymbolToken,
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
    // ORDER & POSITION MANAGEMENT
    // ============================================================
    suspend fun refreshOrdersAndPositions() {
        val ordersResult = apiClient.getOrderBook()
        val positionsResult = apiClient.getPositions()

        ordersResult.onSuccess { orders ->
            _openOrders.value = orders.filter { it.status == "OPEN" || it.status == "PARTIAL" }
            cacheOrders(orders)
        }

        positionsResult.onSuccess { positions ->
            _positions.value = positions.filter { it.netqty != 0 }
            cachePositions(positions)
            calculateDailyPnL(positions)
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
    // TRADING OPERATIONS
    // ============================================================
    suspend fun placeOrderWithSLTP(
        signal: TradeSignal,
        quantity: Int,
        slType: com.ngas.smctrader.model.SLType = com.ngas.smctrader.model.SLType.STRUCTURE_BASED,
        tpType: com.ngas.smctrader.model.TPType = com.ngas.smctrader.model.TPType.RRR_BASED
    ): Result<String> {
        val strike = _selectedStrike.value
        if (strike == null) {
            return Result.failure(Exception("No strike selected"))
        }

        val setup = smcEngine.calculateSLTP(
            entryPrice = signal.entryPrice,
            direction = signal.direction,
            candles = _candles.value,
            orderBlocks = _smcAnalysis.value.orderBlocks,
            fvgs = _smcAnalysis.value.fvgs,
            slType = slType,
            tpType = tpType
        ).apply {
            this.symbol = strike.symbol
            this.token = strike.token
        }

        return if (_isPaperTrading.value) {
            placePaperOrder(setup, quantity)
        } else {
            placeRealOrder(setup, quantity)
        }
    }

    private suspend fun placePaperOrder(setup: TradeSetup, quantity: Int): Result<String> {
        // Simulate paper order
        val orderId = "PAPER_${System.currentTimeMillis()}"
        val order = Order(
            orderid = orderId,
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = if (setup.direction == com.ngas.smctrader.model.Direction.LONG) "BUY" else "SELL",
            exchange = currentExchange,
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

        // 1. Place main market order
        val mainOrderRequest = com.ngas.smctrader.api.PlaceOrderRequest(
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = direction,
            ordertype = "MARKET",
            quantity = quantity
        )

        val mainResult = apiClient.placeOrder(mainOrderRequest)
        if (mainResult.isFailure) return mainResult.map { "" }

        val mainOrderId = mainResult.getOrThrow().orderid

        // 2. Place SL-M order
        val slOrderRequest = com.ngas.smctrader.api.PlaceOrderRequest(
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = oppositeDirection,
            ordertype = "SL-M",
            triggerprice = setup.stopLoss,
            quantity = quantity
        )

        val slResult = apiClient.placeOrder(slOrderRequest)

        // 3. Place TP Limit order
        val tpOrderRequest = com.ngas.smctrader.api.PlaceOrderRequest(
            tradingsymbol = setup.symbol,
            symboltoken = setup.token,
            transactiontype = oppositeDirection,
            ordertype = "LIMIT",
            price = setup.takeProfit,
            quantity = quantity
        )

        val tpResult = apiClient.placeOrder(tpOrderRequest)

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
            apiClient.modifyOrder(request).map { true }
        } else {
            Result.failure(Exception("Order not found"))
        }
    }

    suspend fun cancelOrder(orderId: String): Result<Boolean> {
        val order = _openOrders.value.find { it.orderid == orderId }
        return if (order != null) {
            apiClient.cancelOrder(order.variety, orderId)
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

                apiClient.placeOrder(request).onSuccess {
                    count++
                }
            }
        }

        // Cancel all pending orders
        for (order in _openOrders.value) {
            if (order.status == "OPEN" || order.status == "PARTIAL") {
                apiClient.cancelOrder(order.variety, order.orderid)
            }
        }

        refreshOrdersAndPositions()
        return Result.success(count)
    }

    // ============================================================
    // STRIKE SELECTION
    // ============================================================
    suspend fun loadOptionChain(): Result<List<TokenMapping>> {
        return apiClient.getOptionChain(currentExchange, currentSymbolToken, currentExpiry)
            .onSuccess { mappings ->
                // Auto-select ATM strike
                val ltp = _ltp.value
                val atmStrike = mappings.minByOrNull { abs(it.strike - ltp) }
                atmStrike?.let { _selectedStrike.value = it }
            }
    }

    fun selectStrike(mapping: TokenMapping) {
        _selectedStrike.value = mapping
        // Reconnect WebSocket with new token
        val tokens = mutableListOf(currentSymbolToken, mapping.token)
        apiClient.connectWebSocket(tokens)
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