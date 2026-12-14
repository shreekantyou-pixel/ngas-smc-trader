package com.ngas.smctrader.smc

import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.Direction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SMCEngine {

    companion object {
        const val MIN_CANDLES_FOR_ANALYSIS = 50
        const val SWING_LOOKBACK = 5
        const val CISD_BODY_MULTIPLIER = 1.5
        const val FVG_MIN_GAP_POINTS = 5.0 // Minimum gap in points for NGas Mini
    }

    // ============================================================
    // MAIN ANALYSIS ENTRY POINT
    // ============================================================
    suspend fun analyze(candles: List<Candle>): SMCAnalysisResult = withContext(Dispatchers.Default) {
        if (candles.size < MIN_CANDLES_FOR_ANALYSIS) {
            return@withContext SMCAnalysisResult()
        }

        val reversedCandles = candles.reversed() // Oldest first for analysis
        val swingPoints = detectSwingPoints(reversedCandles)
        val fvgs = detectFVG(reversedCandles)
        val chochs = detectCHoCH(reversedCandles, swingPoints)
        val cisds = detectCISD(reversedCandles)
        val orderBlocks = detectOrderBlocks(reversedCandles, fvgs, chochs, swingPoints)
        val ifvgs = detectIFVG(fvgs, reversedCandles)
        val currentTrend = determineTrend(reversedCandles, swingPoints, chochs)

        SMCAnalysisResult(
            fvgs = fvgs,
            ifvgs = ifvgs,
            chochs = chochs,
            cisds = cisds,
            orderBlocks = orderBlocks,
            swingPoints = swingPoints,
            currentTrend = currentTrend
        )
    }

    // ============================================================
    // A. FVG (Fair Value Gap) DETECTION
    // ============================================================
    fun detectFVG(candles: List<Candle>): List<FVG> {
        val fvgs = mutableListOf<FVG>()

        for (i in 2 until candles.size) {
            val candle0 = candles[i - 2] // First candle
            val candle1 = candles[i - 1] // Middle candle (gap candle)
            val candle2 = candles[i]     // Current candle

            // Bullish FVG: candle[i-2].high < candle[i].low (gap up)
            if (candle0.high < candle2.low) {
                val gapSize = candle2.low - candle0.high
                if (gapSize >= FVG_MIN_GAP_POINTS) {
                    val isFilled = checkFVGFilled(candles, i, FVGType.BULLISH_FVG, candle0.high, candle2.low)
                    val mitigationIndex = if (isFilled) findMitigationCandle(candles, i, FVGType.BULLISH_FVG, candle0.high, candle2.low) else null

                    fvgs.add(FVG(
                        type = FVGType.BULLISH_FVG,
                        top = candle2.low,
                        bottom = candle0.high,
                        candleIndex = i,
                        isFilled = isFilled,
                        mitigationCandleIndex = mitigationIndex
                    ))
                }
            }

            // Bearish FVG: candle[i-2].low > candle[i].high (gap down)
            if (candle0.low > candle2.high) {
                val gapSize = candle0.low - candle2.high
                if (gapSize >= FVG_MIN_GAP_POINTS) {
                    val isFilled = checkFVGFilled(candles, i, FVGType.BEARISH_FVG, candle2.high, candle0.low)
                    val mitigationIndex = if (isFilled) findMitigationCandle(candles, i, FVGType.BEARISH_FVG, candle2.high, candle0.low) else null

                    fvgs.add(FVG(
                        type = FVGType.BEARISH_FVG,
                        top = candle0.low,
                        bottom = candle2.high,
                        candleIndex = i,
                        isFilled = isFilled,
                        mitigationCandleIndex = mitigationIndex
                    ))
                }
            }
        }

        return fvgs
    }

    private fun checkFVGFilled(candles: List<Candle>, startIndex: Int, type: FVGType, gapTop: Double, gapBottom: Double): Boolean {
        for (j in startIndex + 1 until candles.size) {
            val candle = candles[j]
            when (type) {
                FVGType.BULLISH_FVG -> {
                    if (candle.low <= gapBottom) return true
                }
                FVGType.BEARISH_FVG -> {
                    if (candle.high >= gapTop) return true
                }
            }
        }
        return false
    }

    private fun findMitigationCandle(candles: List<Candle>, startIndex: Int, type: FVGType, gapTop: Double, gapBottom: Double): Int? {
        for (j in startIndex + 1 until candles.size) {
            val candle = candles[j]
            when (type) {
                FVGType.BULLISH_FVG -> {
                    if (candle.low <= gapBottom) return j
                }
                FVGType.BEARISH_FVG -> {
                    if (candle.high >= gapTop) return j
                }
            }
        }
        return null
    }

    // ============================================================
    // B. IFVG (Inverse Fair Value Gap) DETECTION
    // ============================================================
    fun detectIFVG(fvgs: List<FVG>, candles: List<Candle>): List<IFVG> {
        val ifvgs = mutableListOf<IFVG>()

        for (fvg in fvgs) {
            if (!fvg.isFilled) continue

            val mitigationIndex = fvg.mitigationCandleIndex ?: continue
            if (mitigationIndex >= candles.size) continue

            val mitigationCandle = candles[mitigationIndex]

            when (fvg.type) {
                FVGType.BEARISH_FVG -> {
                    // Bearish FVG filled and price closes above it → Bullish IFVG
                    if (mitigationCandle.close > fvg.top) {
                        ifvgs.add(IFVG(
                            originalFVG = fvg,
                            type = IFVGType.BULLISH_IFVG,
                            flipCandleIndex = mitigationIndex
                        ))
                    }
                }
                FVGType.BULLISH_FVG -> {
                    // Bullish FVG filled and price closes below it → Bearish IFVG
                    if (mitigationCandle.close < fvg.bottom) {
                        ifvgs.add(IFVG(
                            originalFVG = fvg,
                            type = IFVGType.BEARISH_IFVG,
                            flipCandleIndex = mitigationIndex
                        ))
                    }
                }
            }
        }

        return ifvgs
    }

    // ============================================================
    // C. SWING POINT DETECTION (Fractal-based)
    // ============================================================
    fun detectSwingPoints(candles: List<Candle>): List<SwingPoint> {
        val swings = mutableListOf<SwingPoint>()
        val lookback = SWING_LOOKBACK

        for (i in lookback until candles.size - lookback) {
            val current = candles[i]

            // Check for Swing High
            var isSwingHigh = true
            for (j in 1..lookback) {
                if (candles[i - j].high >= current.high || candles[i + j].high >= current.high) {
                    isSwingHigh = false
                    break
                }
            }
            if (isSwingHigh) {
                swings.add(SwingPoint(i, current.high, SwingType.HIGH, current))
            }

            // Check for Swing Low
            var isSwingLow = true
            for (j in 1..lookback) {
                if (candles[i - j].low <= current.low || candles[i + j].low <= current.low) {
                    isSwingLow = false
                    break
                }
            }
            if (isSwingLow) {
                swings.add(SwingPoint(i, current.low, SwingType.LOW, current))
            }
        }

        return swings.sortedBy { it.index }
    }

    // ============================================================
    // D. CHoCH (Change of Character) DETECTION
    // ============================================================
    fun detectCHoCH(candles: List<Candle>, swingPoints: List<SwingPoint>): List<CHoCH> {
        val chochs = mutableListOf<CHoCH>()
        if (swingPoints.size < 4) return chochs

        var lastSwingHigh: SwingPoint? = null
        var lastSwingLow: SwingPoint? = null
        var prevSwingHigh: SwingPoint? = null
        var prevSwingLow: SwingPoint? = null

        for (swing in swingPoints) {
            when (swing.type) {
                SwingType.HIGH -> {
                    prevSwingHigh = lastSwingHigh
                    lastSwingHigh = swing
                }
                SwingType.LOW -> {
                    prevSwingLow = lastSwingLow
                    lastSwingLow = swing
                }
            }

            // Bullish CHoCH: Price breaks previous Lower High in a downtrend
            if (lastSwingHigh != null && prevSwingHigh != null && lastSwingLow != null) {
                if (lastSwingHigh.price > prevSwingHigh.price) {
                    // Check if we were in a downtrend (lower lows and lower highs)
                    if (isDowntrend(swingPoints, lastSwingLow.index)) {
                        chochs.add(CHoCH(
                            type = CHoCHType.BULLISH_CHOCH,
                            candleIndex = lastSwingHigh.index,
                            price = lastSwingHigh.price,
                            previousStructure = MarketStructure.LOWER_HIGH
                        ))
                    }
                }
            }

            // Bearish CHoCH: Price breaks previous Higher Low in an uptrend
            if (lastSwingLow != null && prevSwingLow != null && lastSwingHigh != null) {
                if (lastSwingLow.price < prevSwingLow.price) {
                    // Check if we were in an uptrend (higher highs and higher lows)
                    if (isUptrend(swingPoints, lastSwingHigh.index)) {
                        chochs.add(CHoCH(
                            type = CHoCHType.BEARISH_CHOCH,
                            candleIndex = lastSwingLow.index,
                            price = lastSwingLow.price,
                            previousStructure = MarketStructure.HIGHER_LOW
                        ))
                    }
                }
            }
        }

        return chochs
    }

    private fun isUptrend(swingPoints: List<SwingPoint>, upToIndex: Int): Boolean {
        val relevantSwings = swingPoints.filter { it.index <= upToIndex }.takeLast(6)
        if (relevantSwings.size < 4) return false

        var higherHighs = 0
        var higherLows = 0
        var lastHigh: Double? = null
        var lastLow: Double? = null

        for (swing in relevantSwings) {
            when (swing.type) {
                SwingType.HIGH -> {
                    if (lastHigh != null && swing.price > lastHigh) higherHighs++
                    lastHigh = swing.price
                }
                SwingType.LOW -> {
                    if (lastLow != null && swing.price > lastLow) higherLows++
                    lastLow = swing.price
                }
            }
        }

        return higherHighs >= 1 && higherLows >= 1
    }

    private fun isDowntrend(swingPoints: List<SwingPoint>, upToIndex: Int): Boolean {
        val relevantSwings = swingPoints.filter { it.index <= upToIndex }.takeLast(6)
        if (relevantSwings.size < 4) return false

        var lowerHighs = 0
        var lowerLows = 0
        var lastHigh: Double? = null
        var lastLow: Double? = null

        for (swing in relevantSwings) {
            when (swing.type) {
                SwingType.HIGH -> {
                    if (lastHigh != null && swing.price < lastHigh) lowerHighs++
                    lastHigh = swing.price
                }
                SwingType.LOW -> {
                    if (lastLow != null && swing.price < lastLow) lowerLows++
                    lastLow = swing.price
                }
            }
        }

        return lowerHighs >= 1 && lowerLows >= 1
    }

    // ============================================================
    // E. CISD (Change in State of Delivery) DETECTION
    // ============================================================
    fun detectCISD(candles: List<Candle>): List<CISD> {
        val cisds = mutableListOf<CISD>()
        if (candles.size < 21) return cisds // Need 20 for average + current

        for (i in 20 until candles.size) {
            val current = candles[i]
            val previous = candles[i - 1]

            // Calculate average body size of last 20 candles (excluding current)
            val avgBodySize = candles.subList(i - 20, i).map { it.bodySize }.average()

            // Bullish CISD: After bearish move, large bullish candle closes above open of previous bearish candle
            if (previous.isBearish && current.isBullish) {
                if (current.close > previous.open && current.bodySize > avgBodySize * CISD_BODY_MULTIPLIER) {
                    cisds.add(CISD(
                        type = CISDType.BULLISH_CISD,
                        candleIndex = i,
                        triggerPrice = current.close,
                        bodySize = current.bodySize,
                        isStrong = current.bodySize > avgBodySize * 2.0,
                        avgBodySize = avgBodySize
                    ))
                }
            }

            // Bearish CISD: After bullish move, large bearish candle closes below open of previous bullish candle
            if (previous.isBullish && current.isBearish) {
                if (current.close < previous.open && current.bodySize > avgBodySize * CISD_BODY_MULTIPLIER) {
                    cisds.add(CISD(
                        type = CISDType.BEARISH_CISD,
                        candleIndex = i,
                        triggerPrice = current.close,
                        bodySize = current.bodySize,
                        isStrong = current.bodySize > avgBodySize * 2.0,
                        avgBodySize = avgBodySize
                    ))
                }
            }
        }

        return cisds
    }

    // ============================================================
    // F. ORDER BLOCK DETECTION
    // ============================================================
    fun detectOrderBlocks(
        candles: List<Candle>,
        fvgs: List<FVG>,
        chochs: List<CHoCH>,
        swingPoints: List<SwingPoint>
    ): List<OrderBlock> {
        val orderBlocks = mutableListOf<OrderBlock>()

        for (choch in chochs) {
            val chochIndex = choch.candleIndex

            when (choch.type) {
                CHoCHType.BULLISH_CHOCH -> {
                    // Bullish OB: Last bearish candle before bullish CHoCH + FVG
                    // Look back from CHoCH for the last bearish candle that has an FVG after it
                    for (i in chochIndex - 1 downTo maxOf(0, chochIndex - 20)) {
                        val candle = candles[i]
                        if (candle.isBearish) {
                            // Check if there's a bullish FVG formed after this candle
                            val hasFVGAfter = fvgs.any { it.type == FVGType.BULLISH_FVG && it.candleIndex > i && it.candleIndex <= chochIndex }
                            if (hasFVGAfter) {
                                val ob = OrderBlock(
                                    type = OBType.BULLISH_OB,
                                    top = candle.high,
                                    bottom = candle.low,
                                    candleIndex = i,
                                    strength = OBStrength.FRESH
                                )
                                orderBlocks.add(ob)
                                break // Only the last (closest) bearish candle
                            }
                        }
                    }
                }

                CHoCHType.BEARISH_CHOCH -> {
                    // Bearish OB: Last bullish candle before bearish CHoCH + FVG
                    for (i in chochIndex - 1 downTo maxOf(0, chochIndex - 20)) {
                        val candle = candles[i]
                        if (candle.isBullish) {
                            // Check if there's a bearish FVG formed after this candle
                            val hasFVGAfter = fvgs.any { it.type == FVGType.BEARISH_FVG && it.candleIndex > i && it.candleIndex <= chochIndex }
                            if (hasFVGAfter) {
                                val ob = OrderBlock(
                                    type = OBType.BEARISH_OB,
                                    top = candle.high,
                                    bottom = candle.low,
                                    candleIndex = i,
                                    strength = OBStrength.FRESH
                                )
                                orderBlocks.add(ob)
                                break // Only the last (closest) bullish candle
                            }
                        }
                    }
                }
            }
        }

        // Update OB strength based on price action
        return updateOBStrength(orderBlocks, candles)
    }

    private fun updateOBStrength(orderBlocks: List<OrderBlock>, candles: List<Candle>): List<OrderBlock> {
        return orderBlocks.map { ob ->
            var testCount = 0
            var isMitigated = false

            // Check candles after OB formation
            for (i in ob.candleIndex + 1 until candles.size) {
                val candle = candles[i]

                if (ob.type == OBType.BULLISH_OB) {
                    if (candle.low <= ob.top && candle.low >= ob.bottom) {
                        testCount++
                    }
                    if (candle.close < ob.bottom) {
                        isMitigated = true
                        break
                    }
                } else {
                    if (candle.high >= ob.bottom && candle.high <= ob.top) {
                        testCount++
                    }
                    if (candle.close > ob.top) {
                        isMitigated = true
                        break
                    }
                }
            }

            val strength = when {
                isMitigated -> OBStrength.MITIGATED
                testCount > 0 -> OBStrength.TESTED
                else -> OBStrength.FRESH
            }

            ob.copy(strength = strength, testCount = testCount, isMitigated = isMitigated)
        }
    }

    // ============================================================
    // G. TREND DETERMINATION
    // ============================================================
    private fun determineTrend(candles: List<Candle>, swingPoints: List<SwingPoint>, chochs: List<CHoCH>): TrendDirection {
        if (chochs.isEmpty()) return TrendDirection.NEUTRAL

        val lastCHoCH = chochs.last()
        return when (lastCHoCH.type) {
            CHoCHType.BULLISH_CHOCH -> TrendDirection.BULLISH
            CHoCHType.BEARISH_CHOCH -> TrendDirection.BEARISH
        }
    }

    // ============================================================
    // H. TRADE SETUP FINDER
    // ============================================================
    fun findTradeSetup(
        analysis: SMCAnalysisResult,
        currentPrice: Double,
        currentCandleIndex: Int
    ): TradeSignal? {
        val freshBullishOBs = analysis.orderBlocks.filter {
            it.type == OBType.BULLISH_OB && it.strength == OBStrength.FRESH && !it.isMitigated
        }
        val freshBearishOBs = analysis.orderBlocks.filter {
            it.type == OBType.BEARISH_OB && it.strength == OBStrength.FRESH && !it.isMitigated
        }

        val recentBullishCHoCH = analysis.chochs.lastOrNull { it.type == CHoCHType.BULLISH_CHOCH }
        val recentBearishCHoCH = analysis.chochs.lastOrNull { it.type == CHoCHType.BEARISH_CHoCH }

        val unfilledBullishFVGs = analysis.fvgs.filter { it.type == FVGType.BULLISH_FVG && !it.isFilled }
        val unfilledBearishFVGs = analysis.fvgs.filter { it.type == FVGType.BEARISH_FVG && !it.isFilled }

        // LONG Setup: Price at Bullish OB + Bullish CHoCH confirmed + Bullish FVG present
        for (ob in freshBullishOBs) {
            if (currentPrice >= ob.bottom && currentPrice <= ob.top) {
                if (recentBullishCHoCH != null && unfilledBullishFVGs.isNotEmpty()) {
                    val sl = ob.bottom - 10.0 // 10 points below OB
                    val risk = currentPrice - sl
                    val tp = currentPrice + (risk * 2.0) // 1:2 RR

                    return TradeSignal(
                        direction = Direction.LONG,
                        entryPrice = currentPrice,
                        stopLoss = sl,
                        takeProfit = tp,
                        signalType = SignalType.OB_TOUCH_CHOCH_CONFIRM,
                        confidence = 0.8,
                        reason = "Bullish OB touch with CHoCH confirmation and unfilled FVG"
                    )
                }
            }
        }

        // SHORT Setup: Price at Bearish OB + Bearish CHoCH confirmed + Bearish FVG present
        for (ob in freshBearishOBs) {
            if (currentPrice >= ob.bottom && currentPrice <= ob.top) {
                if (recentBearishCHoCH != null && unfilledBearishFVGs.isNotEmpty()) {
                    val sl = ob.top + 10.0 // 10 points above OB
                    val risk = sl - currentPrice
                    val tp = currentPrice - (risk * 2.0) // 1:2 RR

                    return TradeSignal(
                        direction = Direction.SHORT,
                        entryPrice = currentPrice,
                        stopLoss = sl,
                        takeProfit = tp,
                        signalType = SignalType.OB_TOUCH_CHOCH_CONFIRM,
                        confidence = 0.8,
                        reason = "Bearish OB touch with CHoCH confirmation and unfilled FVG"
                    )
                }
            }
        }

        // CISD Reversal Setup
        val recentCISD = analysis.cisds.lastOrNull()
        if (recentCISD != null) {
            val candlesSinceCISD = currentCandleIndex - recentCISD.candleIndex
            if (candlesSinceCISD <= 5) { // Within 5 candles of CISD
                when (recentCISD.type) {
                    CISDType.BULLISH_CISD -> {
                        val sl = currentPrice - 20.0
                        val risk = currentPrice - sl
                        return TradeSignal(
                            direction = Direction.LONG,
                            entryPrice = currentPrice,
                            stopLoss = sl,
                            takeProfit = currentPrice + (risk * 2.0),
                            signalType = SignalType.CISD_REVERSAL,
                            confidence = 0.65,
                            reason = "Bullish CISD reversal detected"
                        )
                    }
                    CISDType.BEARISH_CISD -> {
                        val sl = currentPrice + 20.0
                        val risk = sl - currentPrice
                        return TradeSignal(
                            direction = Direction.SHORT,
                            entryPrice = currentPrice,
                            stopLoss = sl,
                            takeProfit = currentPrice - (risk * 2.0),
                            signalType = SignalType.CISD_REVERSAL,
                            confidence = 0.65,
                            reason = "Bearish CISD reversal detected"
                        )
                    }
                }
            }
        }

        return null
    }

    // ============================================================
    // I. ATR CALCULATION
    // ============================================================
    fun calculateATR(candles: List<Candle>, period: Int = 14): Double {
        if (candles.size < period + 1) return 0.0

        val trValues = mutableListOf<Double>()
        for (i in 1 until candles.size) {
            val current = candles[i]
            val previous = candles[i - 1]

            val tr1 = current.high - current.low
            val tr2 = abs(current.high - previous.close)
            val tr3 = abs(current.low - previous.close)

            trValues.add(maxOf(tr1, tr2, tr3))
        }

        // Simple moving average of TR
        val recentTR = trValues.takeLast(period)
        return recentTR.average()
    }

    // ============================================================
    // J. SL/TP CALCULATION
    // ============================================================
    fun calculateSLTP(
        entryPrice: Double,
        direction: Direction,
        candles: List<Candle>,
        orderBlocks: List<OrderBlock>,
        fvgs: List<FVG>,
        slType: SLType = SLType.STRUCTURE_BASED,
        tpType: TPType = TPType.RRR_BASED
    ): TradeSetup {
        val atr = calculateATR(candles)

        val sl = when (slType) {
            SLType.STRUCTURE_BASED -> {
                when (direction) {
                    Direction.LONG -> {
                        // SL below recent swing low or below Bullish OB
                        val bullishOBs = orderBlocks.filter { it.type == OBType.BULLISH_OB && !it.isMitigated }
                        bullishOBs.minOfOrNull { it.bottom } ?: (entryPrice - atr * 1.5)
                    }
                    Direction.SHORT -> {
                        // SL above recent swing high or above Bearish OB
                        val bearishOBs = orderBlocks.filter { it.type == OBType.BEARISH_OB && !it.isMitigated }
                        bearishOBs.maxOfOrNull { it.top } ?: (entryPrice + atr * 1.5)
                    }
                }
            }
            SLType.ATR_BASED -> {
                when (direction) {
                    Direction.LONG -> entryPrice - (atr * 1.5)
                    Direction.SHORT -> entryPrice + (atr * 1.5)
                }
            }
            SLType.FIXED -> {
                when (direction) {
                    Direction.LONG -> entryPrice * 0.98
                    Direction.SHORT -> entryPrice * 1.02
                }
            }
        }

        val tp = when (tpType) {
            TPType.RRR_BASED -> {
                val risk = when (direction) {
                    Direction.LONG -> entryPrice - sl
                    Direction.SHORT -> sl - entryPrice
                }
                when (direction) {
                    Direction.LONG -> entryPrice + (risk * 2.0)
                    Direction.SHORT -> entryPrice - (risk * 2.0)
                }
            }
            TPType.NEXT_OB_BASED -> {
                when (direction) {
                    Direction.LONG -> {
                        // TP at next Bearish OB (resistance)
                        val bearishOBs = orderBlocks.filter { it.type == OBType.BEARISH_OB && it.top > entryPrice && !it.isMitigated }
                        bearishOBs.minOfOrNull { it.top } ?: (entryPrice * 1.04)
                    }
                    Direction.SHORT -> {
                        // TP at next Bullish OB (support)
                        val bullishOBs = orderBlocks.filter { it.type == OBType.BULLISH_OB && it.bottom < entryPrice && !it.isMitigated }
                        bullishOBs.maxOfOrNull { it.bottom } ?: (entryPrice * 0.96)
                    }
                }
            }
            TPType.FIXED -> {
                when (direction) {
                    Direction.LONG -> entryPrice * 1.04
                    Direction.SHORT -> entryPrice * 0.96
                }
            }
        }

        val risk = when (direction) {
            Direction.LONG -> entryPrice - sl
            Direction.SHORT -> sl - entryPrice
        }
        val reward = when (direction) {
            Direction.LONG -> tp - entryPrice
            Direction.SHORT -> entryPrice - tp
        }

        return TradeSetup(
            entryPrice = entryPrice,
            stopLoss = sl,
            takeProfit = tp,
            riskRewardRatio = if (risk > 0) reward / risk else 0.0,
            positionSize = 1,
            direction = direction,
            slType = slType,
            tpType = tpType,
            symbol = "",
            token = ""
        )
    }

    // ============================================================
    // K. TRAILING STOP LOSS
    // ============================================================
    fun trailStopLoss(
        currentPrice: Double,
        initialSL: Double,
        direction: Direction,
        trailPoints: Double = 5.0
    ): Double {
        return when (direction) {
            Direction.LONG -> {
                val newSL = currentPrice - trailPoints
                maxOf(initialSL, newSL) // SL only moves up, never down
            }
            Direction.SHORT -> {
                val newSL = currentPrice + trailPoints
                minOf(initialSL, newSL) // SL only moves down, never up
            }
        }
    }
}