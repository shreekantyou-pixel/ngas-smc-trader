package com.ngas.smctrader.smc

import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.Direction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CommentaryEngine(
    private val smcEngine: SMCEngine
) {

    private val TAG = "CommentaryEngine"

    // State flows for live commentary
    private val _currentCommentary = MutableStateFlow<Commentary?>(null)
    val currentCommentaryFlow = _currentCommentary.asStateFlow()

    private val _commentaryHistory = MutableStateFlow<List<Commentary>>(emptyList())
    val commentaryHistoryFlow = _commentaryHistory.asStateFlow()

    private val _livePrediction = MutableStateFlow<LivePrediction?>(null)
    val livePredictionFlow = _livePrediction.asStateFlow()

    private var lastCandleCount = 0
    private var lastPrice = 0.0

    data class Commentary(
        val id: Long = System.currentTimeMillis(),
        val candleIndex: Int,
        val timestamp: Long,
        val hinglishText: String,
        val englishText: String,
        val type: CommentaryType,
        val priority: Priority
    )

    enum class CommentaryType {
        CANDLE_ANALYSIS,
        FVG_FORMED,
        FVG_FILLED,
        IFVG_FLIP,
        CHOCH_DETECTED,
        CISD_DETECTED,
        OB_FORMED,
        OB_TESTED,
        OB_MITIGATED,
        TREND_CHANGE,
        ENTRY_SIGNAL,
        SL_ADJUSTMENT,
        TP_ADJUSTMENT,
        WARNING,
        INFO
    }

    enum class Priority {
        LOW, MEDIUM, HIGH, CRITICAL
    }

    data class LivePrediction(
        val direction: Direction?,
        val entryZone: PriceZone?,
        val stopLoss: Double?,
        val targets: List<Double>,
        val confidence: Double,
        val reason: String,
        val hinglishSummary: String,
        val riskReward: Double,
        val timeEstimate: String // "5-15 min", "15-30 min", etc.
    )

    data class PriceZone(
        val low: Double,
        val high: Double,
        val mid: Double
    )

    // ============================================================
    // MAIN ENTRY - Called on every new candle or price update
    // ============================================================
    fun onNewCandle(candles: List<Candle>, analysis: SMCAnalysisResult, currentPrice: Double) {
        if (candles.isEmpty()) return

        val latestCandle = candles.last()
        val candleIndex = candles.size - 1

        // 1. Analyze the candle itself
        val candleCommentary = analyzeCandle(latestCandle, candles, candleIndex, currentPrice)

        // 2. Check for new SMC formations
        val smcCommentaries = checkNewSMCFormations(analysis, candleIndex, currentPrice)

        // 3. Generate live prediction
        val prediction = generateLivePrediction(candles, analysis, currentPrice)

        // 4. Combine and emit
        val allCommentaries = mutableListOf<Commentary>()
        candleCommentary?.let { allCommentaries.add(it) }
        allCommentaries.addAll(smcCommentaries)

        for (commentary in allCommentaries) {
            emitCommentary(commentary)
        }

        _livePrediction.value = prediction
        lastCandleCount = candles.size
        lastPrice = currentPrice
    }

    fun onPriceUpdate(currentPrice: Double, analysis: SMCAnalysisResult, candles: List<Candle>) {
        // Real-time price action commentary
        checkPriceAction(currentPrice, analysis, candles)
    }

    // ============================================================
    // CANDLE ANALYSIS IN HINGLISH
    // ============================================================
    private fun analyzeCandle(
        candle: Candle,
        allCandles: List<Candle>,
        index: Int,
        currentPrice: Double
    ): Commentary? {

        val bodySize = candle.bodySize
        val range = candle.range
        val bodyToRangeRatio = if (range > 0) bodySize / range else 0.0
        val upperWick = candle.upperWick
        val lowerWick = candle.lowerWick

        var hinglish = ""
        var english = ""
        var type = CommentaryType.CANDLE_ANALYSIS
        var priority = Priority.MEDIUM

        // Candle type identification
        when {
            candle.isBullish && bodyToRangeRatio > 0.7 && range > 0 -> {
                // Strong bullish candle (Marubozu type)
                hinglish = "Bhai dekho! ${formatPrice(candle.close)} pe **strong bullish candle** bani hai. Body ${formatPercent(bodyToRangeRatio)} hai - matlab buyers full control mein hain. Koi upper wick nahi, pure momentum ke saath upar gayi hai."
                english = "Strong bullish candle formed at ${formatPrice(candle.close)}. Body ratio ${formatPercent(bodyToRangeRatio)} shows buyers in full control with no upper rejection."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.HIGH
            }
            candle.isBearish && bodyToRangeRatio > 0.7 && range > 0 -> {
                // Strong bearish candle
                hinglish = "Arre ye kya hua! ${formatPrice(candle.close)} pe **strong bearish candle** bani. Body ${formatPercent(bodyToRangeRatio)} - sellers dominate kar rahe hain. Koi lower wick nahi, pure selling pressure."
                english = "Strong bearish candle at ${formatPrice(candle.close)}. Body ratio ${formatPercent(bodyToRangeRatio)} shows sellers dominating with pure selling pressure."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.HIGH
            }
            candle.isBullish && lowerWick > bodySize * 2 -> {
                // Hammer / Bullish rejection
                hinglish = "Wah! ${formatPrice(candle.close)} pe **hammer candle** bani. Lower wick ${formatPrice(lowerWick)} ka - matlab ${formatPrice(candle.low)} tak sellers aaye but buyers ne pakad liya. Ye **bullish reversal signal** ho sakta hai agar next candle confirm kare."
                english = "Hammer candle at ${formatPrice(candle.close)}. Lower wick of ${formatPrice(lowerWick)} shows rejection at ${formatPrice(candle.low)}. Potential bullish reversal if confirmed."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.HIGH
            }
            candle.isBearish && upperWick > bodySize * 2 -> {
                // Shooting star / Bearish rejection
                hinglish = "Dekho ${formatPrice(candle.close)} pe **shooting star** bani! Upper wick ${formatPrice(upperWick)} ka - buyers ${formatPrice(candle.high)} tak gaye but sellers ne neeche dhaakel diya. **Bearish reversal** ka signal agar next candle confirm kare."
                english = "Shooting star at ${formatPrice(candle.close)}. Upper wick of ${formatPrice(upperWick)} shows rejection at ${formatPrice(candle.high)}. Bearish reversal signal if confirmed."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.HIGH
            }
            bodyToRangeRatio < 0.2 && range > 0 -> {
                // Doji / Indecision
                hinglish = "Hmm ${formatPrice(candle.close)} pe **doji/indecision candle** bani. Body bahut chhoti (${formatPercent(bodyToRangeRatio)}) - buyers aur sellers dono confused hain. Agli candle direction degi. Wait karo."
                english = "Doji/indecision candle at ${formatPrice(candle.close)}. Tiny body (${formatPercent(bodyToRangeRatio)}) shows equilibrium. Next candle will decide direction."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.MEDIUM
            }
            candle.isBullish && bodyToRangeRatio > 0.4 -> {
                // Normal bullish
                hinglish = "${formatPrice(candle.close)} pe **bullish candle** bani. Body ${formatPercent(bodyToRangeRatio)} - decent buying interest. Trend continue ho sakta hai."
                english = "Bullish candle at ${formatPrice(candle.close)}. Body ${formatPercent(bodyToRangeRatio)} shows decent buying pressure."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.LOW
            }
            candle.isBearish && bodyToRangeRatio > 0.4 -> {
                // Normal bearish
                hinglish = "${formatPrice(candle.close)} pe **bearish candle** bani. Body ${formatPercent(bodyToRangeRatio)} - selling pressure hai. Downside continue ho sakta hai."
                english = "Bearish candle at ${formatPrice(candle.close)}. Body ${formatPercent(bodyToRangeRatio)} shows selling pressure."
                type = CommentaryType.CANDLE_ANALYSIS
                priority = Priority.LOW
            }
        }

        // Add context about previous candles
        if (index >= 2) {
            val prev1 = allCandles[index - 1]
            val prev2 = allCandles[index - 2]

            if (candle.isBullish && prev1.isBullish && prev2.isBullish) {
                hinglish += "\n\n**3 consecutive bullish candles** - strong uptrend! But overbought check karo RSI se."
                english += "\n\n3 consecutive bullish candles - strong uptrend! Check RSI for overbought."
                priority = Priority.HIGH
            } else if (candle.isBearish && prev1.isBearish && prev2.isBearish) {
                hinglish += "\n\n**3 consecutive bearish candles** - strong downtrend! Oversold bounce possible."
                english += "\n\n3 consecutive bearish candles - strong downtrend! Watch for oversold bounce."
                priority = Priority.HIGH
            }
        }

        // Volume context
        if (allCandles.size >= 20) {
            val avgVolume = allCandles.takeLast(20).map { it.volume }.average()
            val volRatio = if (avgVolume > 0) candle.volume.toDouble() / avgVolume else 1.0
            if (volRatio > 2.0) {
                hinglish += "\n\n**Volume ${formatPercent(volRatio)} average se zyada!** - Institutional activity lagti hai."
                english += "\n\n**Volume ${formatPercent(volRatio)}x average!** - Likely institutional activity."
                priority = Priority.HIGH
            }
        }

        return if (hinglish.isNotBlank()) {
            Commentary(
                candleIndex = index,
                timestamp = candle.timestamp,
                hinglishText = hinglish,
                englishText = english,
                type = type,
                priority = priority
            )
        } else null
    }

    // ============================================================
    // CHECK NEW SMC FORMATIONS
    // ============================================================
    private fun checkNewSMCFormations(
        analysis: SMCAnalysisResult,
        currentCandleIndex: Int,
        currentPrice: Double
    ): List<Commentary> {
        val commentaries = mutableListOf<Commentary>()

        // New FVGs (formed in last 3 candles)
        val newFVGs = analysis.fvgs.filter { !it.isFilled && (currentCandleIndex - it.candleIndex) <= 3 }
        for (fvg in newFVGs) {
            val (hinglish, english) = when (fvg.type) {
                com.ngas.smctrader.smc.FVGType.BULLISH_FVG -> {
                    val h = "Arre! **Bullish FVG bani** ${formatPrice(fvg.bottom)}-${formatPrice(fvg.top)} ke beech. Ye **gap up** hai - price yahan se bounce kar sakta hai. Agar price yahan aaye to **buy entry** consider karo SL ${formatPrice(fvg.bottom - 10)} ke neeche."
                    val e = "Bullish FVG formed at ${formatPrice(fvg.bottom)}-${formatPrice(fvg.top)}. Gap up zone - price may bounce from here. Buy entry with SL below ${formatPrice(fvg.bottom - 10)}."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.FVGType.BEARISH_FVG -> {
                    val h = "Dekho! **Bearish FVG bani** ${formatPrice(fvg.bottom)}-${formatPrice(fvg.top)} ke beech. **Gap down** - price yahan resistance paa sakta hai. Sell entry yahan SL ${formatPrice(fvg.top + 10)} ke upar."
                    val e = "Bearish FVG formed at ${formatPrice(fvg.bottom)}-${formatPrice(fvg.top)}. Gap down zone - resistance expected. Sell entry with SL above ${formatPrice(fvg.top + 10)}."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = fvg.candleIndex,
                timestamp = fvg.timestamp,
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.FVG_FORMED,
                priority = Priority.HIGH
            ))
        }

        // FVG Filled
        val newlyFilledFVGs = analysis.fvgs.filter { it.isFilled && it.mitigationCandleIndex != null && (currentCandleIndex - (it.mitigationCandleIndex!!)) <= 2 }
        for (fvg in newlyFilledFVGs) {
            val (hinglish, english) = when (fvg.type) {
                com.ngas.smctrader.smc.FVGType.BULLISH_FVG -> {
                    val h = "Bullish FVG **bhar gayi** ${formatPrice(fvg.bottom)} pe! Gap fill hua. Ab ye **support ban gayi** - price yahan se upar ja sakta hai."
                    val e = "Bullish FVG filled at ${formatPrice(fvg.bottom)}. Gap filled - now acts as support. Price may go up from here."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.FVGType.BEARISH_FVG -> {
                    val h = "Bearish FVG **bhar gayi** ${formatPrice(fvg.top)} pe! Gap fill hua. Ab ye **resistance ban gayi** - price yahan se neeche aa sakta hai."
                    val e = "Bearish FVG filled at ${formatPrice(fvg.top)}. Gap filled - now acts as resistance. Price may drop from here."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = fvg.mitigationCandleIndex!!,
                timestamp = System.currentTimeMillis(),
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.FVG_FILLED,
                priority = Priority.HIGH
            ))
        }

        // New CHoCH
        val newCHoCHs = analysis.chochs.filter { (currentCandleIndex - it.candleIndex) <= 3 }
        for (choch in newCHoCHs) {
            val (hinglish, english) = when (choch.type) {
                com.ngas.smctrader.smc.CHoCHType.BULLISH_CHOCH -> {
                    val h = "**BULLISH CHoCH!** ${formatPrice(choch.price)} pe **Change of Character** hua. Downtrend toot gaya - lower high break hua. **Trend reversal** ka strong signal! Ab bullish bias rakho."
                    val e = "BULLISH CHoCH at ${formatPrice(choch.price)}! Change of Character - downtrend broken, lower high breached. Strong trend reversal signal. Switch to bullish bias."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.CHoCHType.BEARISH_CHOCH -> {
                    val h = "**BEARISH CHoCH!** ${formatPrice(choch.price)} pe **Change of Character** hua. Uptrend toot gaya - higher low break hua. **Trend reversal** ka strong signal! Ab bearish bias rakho."
                    val e = "BEARISH CHoCH at ${formatPrice(choch.price)}! Change of Character - uptrend broken, higher low breached. Strong trend reversal signal. Switch to bearish bias."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = choch.candleIndex,
                timestamp = choch.timestamp,
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.CHOCH_DETECTED,
                priority = Priority.CRITICAL
            ))
        }

        // New CISD
        val newCISDs = analysis.cisds.filter { (currentCandleIndex - it.candleIndex) <= 3 }
        for (cisd in newCISDs) {
            val (hinglish, english) = when (cisd.type) {
                com.ngas.smctrader.smc.CISDType.BULLISH_CISD -> {
                    val h = "**BULLISH CISD!** ${formatPrice(cisd.triggerPrice)} pe **Change in State of Delivery**. Bearish move ke baad strong bullish candle aayi jo previous candle ke open ke upar close hui. Body ${formatPrice(cisd.bodySize)} (avg se ${formatRatio(cisd.bodySize / cisd.avgBodySize)}x bada). **Reversal confirm** ho raha hai."
                    val e = "BULLISH CISD at ${formatPrice(cisd.triggerPrice)}! Change in State of Delivery. Strong bullish candle after bearish move closing above previous open. Body ${formatPrice(cisd.bodySize)} (${formatRatio(cisd.bodySize / cisd.avgBodySize)}x avg). Reversal confirming."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.CISDType.BEARISH_CISD -> {
                    val h = "**BEARISH CISD!** ${formatPrice(cisd.triggerPrice)} pe **Change in State of Delivery**. Bullish move ke baad strong bearish candle aayi jo previous candle ke open ke neeche close hui. Body ${formatPrice(cisd.bodySize)} (avg se ${formatRatio(cisd.bodySize / cisd.avgBodySize)}x bada). **Reversal confirm** ho raha hai."
                    val e = "BEARISH CISD at ${formatPrice(cisd.triggerPrice)}! Change in State of Delivery. Strong bearish candle after bullish move closing below previous open. Body ${formatPrice(cisd.bodySize)} (${formatRatio(cisd.bodySize / cisd.avgBodySize)}x avg). Reversal confirming."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = cisd.candleIndex,
                timestamp = cisd.timestamp,
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.CISD_DETECTED,
                priority = Priority.CRITICAL
            ))
        }

        // New Order Blocks
        val newOBs = analysis.orderBlocks.filter { it.strength == com.ngas.smctrader.smc.OBStrength.FRESH && (currentCandleIndex - it.candleIndex) <= 5 }
        for (ob in newOBs) {
            val (hinglish, english) = when (ob.type) {
                com.ngas.smctrader.smc.OBType.BULLISH_OB -> {
                    val h = "**BULLISH ORDER BLOCK bana!** ${formatPrice(ob.bottom)}-${formatPrice(ob.top)} zone. Ye **institutional buying zone** hai. Price yahan aaye to **buy karo** SL ${formatPrice(ob.bottom - 10)}. Target: next bearish OB ya 1:2 RR."
                    val e = "BULLISH ORDER BLOCK formed at ${formatPrice(ob.bottom)}-${formatPrice(ob.top)}. Institutional buying zone. Buy on test with SL below ${formatPrice(ob.bottom - 10)}. Target: next bearish OB or 1:2 RR."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.OBType.BEARISH_OB -> {
                    val h = "**BEARISH ORDER BLOCK bana!** ${formatPrice(ob.bottom)}-${formatPrice(ob.top)} zone. Ye **institutional selling zone** hai. Price yahan aaye to **sell karo** SL ${formatPrice(ob.top + 10)}. Target: next bullish OB ya 1:2 RR."
                    val e = "BEARISH ORDER BLOCK formed at ${formatPrice(ob.bottom)}-${formatPrice(ob.top)}. Institutional selling zone. Sell on test with SL above ${formatPrice(ob.top + 10)}. Target: next bullish OB or 1:2 RR."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = ob.candleIndex,
                timestamp = ob.timestamp,
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.OB_FORMED,
                priority = Priority.HIGH
            ))
        }

        // OB Tested
        val testedOBs = analysis.orderBlocks.filter { it.testCount > 0 && it.strength == com.ngas.smctrader.smc.OBStrength.TESTED && (currentCandleIndex - it.candleIndex) <= 10 }
        for (ob in testedOBs) {
            val (hinglish, english) = when (ob.type) {
                com.ngas.smctrader.smc.OBType.BULLISH_OB -> {
                    val h = "Bullish OB **test hua ${ob.testCount} baar** ${formatPrice(ob.midPrice)} pe. Abhi tak hold kiya - **strong support** hai. Ek baar aur test hua to entry le sakte hain."
                    val e = "Bullish OB tested ${ob.testCount}x at ${formatPrice(ob.midPrice)}. Still holding - strong support. One more test = entry opportunity."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.OBType.BEARISH_OB -> {
                    val h = "Bearish OB **test hua ${ob.testCount} baar** ${formatPrice(ob.midPrice)} pe. Abhi tak hold kiya - **strong resistance** hai. Ek baar aur test hua to short entry le sakte hain."
                    val e = "Bearish OB tested ${ob.testCount}x at ${formatPrice(ob.midPrice)}. Still holding - strong resistance. One more test = short opportunity."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = currentCandleIndex,
                timestamp = System.currentTimeMillis(),
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.OB_TESTED,
                priority = Priority.MEDIUM
            ))
        }

        // OB Mitigated
        val mitigatedOBs = analysis.orderBlocks.filter { it.isMitigated && it.strength == com.ngas.smctrader.smc.OBStrength.MITIGATED && (currentCandleIndex - it.candleIndex) <= 10 }
        for (ob in mitigatedOBs) {
            val (hinglish, english) = when (ob.type) {
                com.ngas.smctrader.smc.OBType.BULLISH_OB -> {
                    val h = "**Bullish OB TOOT GAYA!** ${formatPrice(ob.bottom)} ke neeche close hua. Ab ye **support nahi raha** - bullish bias weak ho gaya. Long positions me careful raho."
                    val e = "Bullish OB BROKEN! Closed below ${formatPrice(ob.bottom)}. No longer support - bullish bias weakened. Be careful with longs."
                    Pair(h, e)
                }
                com.ngas.smctrader.smc.OBType.BEARISH_OB -> {
                    val h = "**Bearish OB TOOT GAYA!** ${formatPrice(ob.top)} ke upar close hua. Ab ye **resistance nahi raha** - bearish bias weak ho gaya. Short positions me careful raho."
                    val e = "Bearish OB BROKEN! Closed above ${formatPrice(ob.top)}. No longer resistance - bearish bias weakened. Be careful with shorts."
                    Pair(h, e)
                }
            }
            commentaries.add(Commentary(
                candleIndex = currentCandleIndex,
                timestamp = System.currentTimeMillis(),
                hinglishText = hinglish,
                englishText = english,
                type = CommentaryType.OB_MITIGATED,
                priority = Priority.HIGH
            ))
        }

        // IFVG Flip
        for (ifvg in analysis.ifvgs) {
            if ((currentCandleIndex - ifvg.flipCandleIndex) <= 3) {
                val (hinglish, english) = when (ifvg.type) {
                    com.ngas.smctrader.smc.IFVGType.BULLISH_IFVG -> {
                        val h = "**BULLISH IFVG!** Bearish FVG bhar gayi aur price uske upar close hua. Ab ye **support flip ho gayi** ${formatPrice(ifvg.bottom)}-${formatPrice(ifvg.top)}. Price yahan aaye to buy!"
                        val e = "BULLISH IFVG! Bearish FVG filled and price closed above. Now flipped to support at ${formatPrice(ifvg.bottom)}-${formatPrice(ifvg.top)}. Buy on test."
                        Pair(h, e)
                    }
                    com.ngas.smctrader.smc.IFVGType.BEARISH_IFVG -> {
                        val h = "**BEARISH IFVG!** Bullish FVG bhar gayi aur price uske neeche close hua. Ab ye **resistance flip ho gayi** ${formatPrice(ifvg.bottom)}-${formatPrice(ifvg.top)}. Price yahan aaye to sell!"
                        val e = "BEARISH IFVG! Bullish FVG filled and price closed below. Now flipped to resistance at ${formatPrice(ifvg.bottom)}-${formatPrice(ifvg.top)}. Sell on test."
                        Pair(h, e)
                    }
                }
                commentaries.add(Commentary(
                    candleIndex = ifvg.flipCandleIndex,
                    timestamp = System.currentTimeMillis(),
                    hinglishText = hinglish,
                    englishText = english,
                    type = CommentaryType.IFVG_FLIP,
                    priority = Priority.HIGH
                ))
            }
        }

        return commentaries
    }

    // ============================================================
    // LIVE PREDICTION ENGINE
    // ============================================================
    private fun generateLivePrediction(
        candles: List<Candle>,
        analysis: SMCAnalysisResult,
        currentPrice: Double
    ): LivePrediction? {

        val freshBullishOBs = analysis.orderBlocks.filter {
            it.type == com.ngas.smctrader.smc.OBType.BULLISH_OB &&
            it.strength == com.ngas.smctrader.smc.OBStrength.FRESH &&
            !it.isMitigated
        }
        val freshBearishOBs = analysis.orderBlocks.filter {
            it.type == com.ngas.smctrader.smc.OBType.BEARISH_OB &&
            it.strength == com.ngas.smctrader.smc.OBStrength.FRESH &&
            !it.isMitigated
        }

        val unfilledBullishFVGs = analysis.fvgs.filter { it.type == com.ngas.smctrader.smc.FVGType.BULLISH_FVG && !it.isFilled }
        val unfilledBearishFVGs = analysis.fvgs.filter { it.type == com.ngas.smctrader.smc.FVGType.BEARISH_FVG && !it.isFilled }

        val latestCHoCH = analysis.chochs.lastOrNull()
        val latestCISD = analysis.cisds.lastOrNull()
        val currentTrend = analysis.currentTrend

        // LONG SETUP CHECK
        var bestLongSetup: TradeSetup? = null
        var longConfidence = 0.0
        var longReason = ""

        for (ob in freshBullishOBs) {
            if (currentPrice >= ob.bottom && currentPrice <= ob.top * 1.005) { // Price at or near OB
                val hasCHoCH = latestCHoCH?.type == com.ngas.smctrader.smc.CHoCHType.BULLISH_CHOCH
                val hasFVG = unfilledBullishFVGs.isNotEmpty()
                val hasCISD = latestCISD?.type == com.ngas.smctrader.smc.CISDType.BULLISH_CISD

                var confidence = 0.5
                var reasons = mutableListOf<String>()

                if (hasCHoCH) { confidence += 0.2; reasons.add("Bullish CHoCH confirmed") }
                if (hasFVG) { confidence += 0.15; reasons.add("Unfilled bullish FVG present") }
                if (hasCISD) { confidence += 0.15; reasons.add("Bullish CISD reversal") }
                if (currentTrend == com.ngas.smctrader.smc.TrendDirection.BULLISH) { confidence += 0.1; reasons.add("Bullish trend") }

                confidence = minOf(confidence, 0.95)

                if (confidence > longConfidence) {
                    longConfidence = confidence
                    longReason = reasons.joinToString(" + ")
                    bestLongSetup = smcEngine.calculateSLTP(
                        entryPrice = currentPrice,
                        direction = Direction.LONG,
                        candles = candles,
                        orderBlocks = analysis.orderBlocks,
                        fvgs = analysis.fvgs
                    )
                }
            }
        }

        // SHORT SETUP CHECK
        var bestShortSetup: TradeSetup? = null
        var shortConfidence = 0.0
        var shortReason = ""

        for (ob in freshBearishOBs) {
            if (currentPrice <= ob.top && currentPrice >= ob.bottom * 0.995) {
                val hasCHoCH = latestCHoCH?.type == com.ngas.smctrader.smc.CHoCHType.BEARISH_CHOCH
                val hasFVG = unfilledBearishFVGs.isNotEmpty()
                val hasCISD = latestCISD?.type == com.ngas.smctrader.smc.CISDType.BEARISH_CISD

                var confidence = 0.5
                var reasons = mutableListOf<String>()

                if (hasCHoCH) { confidence += 0.2; reasons.add("Bearish CHoCH confirmed") }
                if (hasFVG) { confidence += 0.15; reasons.add("Unfilled bearish FVG present") }
                if (hasCISD) { confidence += 0.15; reasons.add("Bearish CISD reversal") }
                if (currentTrend == com.ngas.smctrader.smc.TrendDirection.BEARISH) { confidence += 0.1; reasons.add("Bearish trend") }

                confidence = minOf(confidence, 0.95)

                if (confidence > shortConfidence) {
                    shortConfidence = confidence
                    shortReason = reasons.joinToString(" + ")
                    bestShortSetup = smcEngine.calculateSLTP(
                        entryPrice = currentPrice,
                        direction = Direction.SHORT,
                        candles = candles,
                        orderBlocks = analysis.orderBlocks,
                        fvgs = analysis.fvgs
                    )
                }
            }
        }

        // Determine best direction
        return if (longConfidence > shortConfidence && bestLongSetup != null && longConfidence > 0.55) {
            val targets = calculateTargets(bestLongSetup, analysis, Direction.LONG)
            val hinglish = buildLongHinglishSummary(bestLongSetup, longReason, targets, longConfidence)
            LivePrediction(
                direction = Direction.LONG,
                entryZone = PriceZone(
                    low = bestLongSetup.entryPrice * 0.998,
                    high = bestLongSetup.entryPrice * 1.002,
                    mid = bestLongSetup.entryPrice
                ),
                stopLoss = bestLongSetup.stopLoss,
                targets = targets,
                confidence = longConfidence,
                reason = longReason,
                hinglishSummary = hinglish,
                riskReward = bestLongSetup.riskRewardRatio,
                timeEstimate = estimateTimeToTarget(candles, bestLongSetup, Direction.LONG)
            )
        } else if (shortConfidence > longConfidence && bestShortSetup != null && shortConfidence > 0.55) {
            val targets = calculateTargets(bestShortSetup, analysis, Direction.SHORT)
            val hinglish = buildShortHinglishSummary(bestShortSetup, shortReason, targets, shortConfidence)
            LivePrediction(
                direction = Direction.SHORT,
                entryZone = PriceZone(
                    low = bestShortSetup.entryPrice * 0.998,
                    high = bestShortSetup.entryPrice * 1.002,
                    mid = bestShortSetup.entryPrice
                ),
                stopLoss = bestShortSetup.stopLoss,
                targets = targets,
                confidence = shortConfidence,
                reason = shortReason,
                hinglishSummary = hinglish,
                riskReward = bestShortSetup.riskRewardRatio,
                timeEstimate = estimateTimeToTarget(candles, bestShortSetup, Direction.SHORT)
            )
        } else {
            // No clear setup - wait and watch
            val hinglish = "Abhi **clear setup nahi hai bhai**. Price ${formatPrice(currentPrice)} pe consolidate ho rahi hai. **Wait karo** - ya koi OB test hone do, ya CHoCH confirm hone do. Paper trade mode mein practice karo."
            LivePrediction(
                direction = null,
                entryZone = null,
                stopLoss = null,
                targets = emptyList(),
                confidence = 0.0,
                reason = "No clear setup - consolidating",
                hinglishSummary = hinglish,
                riskReward = 0.0,
                timeEstimate = "Wait for setup"
            )
        }
    }

    private fun calculateTargets(setup: TradeSetup, analysis: SMCAnalysisResult, direction: Direction): List<Double> {
        val targets = mutableListOf<Double>()
        targets.add(setup.takeProfit) // Primary TP (1:2 RR)

        // Add next OB as secondary target
        when (direction) {
            Direction.LONG -> {
                val nextBearishOB = analysis.orderBlocks
                    .filter { it.type == com.ngas.smctrader.smc.OBType.BEARISH_OB && it.top > setup.entryPrice && !it.isMitigated }
                    .minByOrNull { it.top }
                nextBearishOB?.let { targets.add(it.top) }
            }
            Direction.SHORT -> {
                val nextBullishOB = analysis.orderBlocks
                    .filter { it.type == com.ngas.smctrader.smc.OBType.BULLISH_OB && it.bottom < setup.entryPrice && !it.isMitigated }
                    .maxByOrNull { it.bottom }
                nextBullishOB?.let { targets.add(it.bottom) }
            }
        }

        // Add 1:3 RR target
        val risk = when (direction) {
            Direction.LONG -> setup.entryPrice - setup.stopLoss
            Direction.SHORT -> setup.stopLoss - setup.entryPrice
        }
        val target3 = when (direction) {
            Direction.LONG -> setup.entryPrice + (risk * 3.0)
            Direction.SHORT -> setup.entryPrice - (risk * 3.0)
        }
        targets.add(target3)

        return targets.distinct().sorted()
    }

    private fun buildLongHinglishSummary(setup: TradeSetup, reason: String, targets: List<Double>, confidence: Double): String {
        val confPercent = (confidence * 100).toInt()
        val risk = setup.entryPrice - setup.stopLoss
        val reward = setup.takeProfit - setup.entryPrice
        val rr = if (risk > 0) reward / risk else 0.0

        return """
        🟢 **LONG SETUP DETECTED** (${confPercent}% confidence)
        
        **Reason:** $reason
        
        **Entry Zone:** ${formatPrice(setup.entryPrice * 0.998)} - ${formatPrice(setup.entryPrice * 1.002)} (Current: ${formatPrice(setup.entryPrice)})
        **Stop Loss:** ${formatPrice(setup.stopLoss)} (${formatPrice(risk)} points risk)
        **Target 1:** ${formatPrice(targets[0])} (1:2 RR = ${formatRatio(rr)})
        **Target 2:** ${if (targets.size > 1) formatPrice(targets[1]) else "Next Bearish OB"}
        **Target 3:** ${if (targets.size > 2) formatPrice(targets[2]) else "1:3 RR"}
        
        **Action:** Price Bullish OB pe hai. **Buy limit laga do** entry zone pe. SL strict rakho ${formatPrice(setup.stopLoss)} pe.
        **Risk:** 1 lot (250 qty) = ₹${formatINR(risk * 250)} risk per lot.
        """.trimIndent()
    }

    private fun buildShortHinglishSummary(setup: TradeSetup, reason: String, targets: List<Double>, confidence: Double): String {
        val confPercent = (confidence * 100).toInt()
        val risk = setup.stopLoss - setup.entryPrice
        val reward = setup.entryPrice - setup.takeProfit
        val rr = if (risk > 0) reward / risk else 0.0

        return """
        🔴 **SHORT SETUP DETECTED** (${confPercent}% confidence)
        
        **Reason:** $reason
        
        **Entry Zone:** ${formatPrice(setup.entryPrice * 0.998)} - ${formatPrice(setup.entryPrice * 1.002)} (Current: ${formatPrice(setup.entryPrice)})
        **Stop Loss:** ${formatPrice(setup.stopLoss)} (${formatPrice(risk)} points risk)
        **Target 1:** ${formatPrice(targets[0])} (1:2 RR = ${formatRatio(rr)})
        **Target 2:** ${if (targets.size > 1) formatPrice(targets[1]) else "Next Bullish OB"}
        **Target 3:** ${if (targets.size > 2) formatPrice(targets[2]) else "1:3 RR"}
        
        **Action:** Price Bearish OB pe hai. **Sell limit laga do** entry zone pe. SL strict rakho ${formatPrice(setup.stopLoss)} pe.
        **Risk:** 1 lot (250 qty) = ₹${formatINR(risk * 250)} risk per lot.
        """.trimIndent()
    }

    private fun estimateTimeToTarget(candles: List<Candle>, setup: TradeSetup, direction: Direction): String {
        if (candles.size < 20) return "5-15 min"

        val avgRange = candles.takeLast(20).map { it.range }.average()
        val distanceToTarget = when (direction) {
            Direction.LONG -> setup.takeProfit - setup.entryPrice
            Direction.SHORT -> setup.entryPrice - setup.takeProfit
        }

        val candlesNeeded = if (avgRange > 0) (distanceToTarget / avgRange).ceil().toInt() else 3
        val minutes = candlesNeeded * 5

        return when {
            minutes <= 15 -> "5-15 min"
            minutes <= 30 -> "15-30 min"
            minutes <= 60 -> "30-60 min"
            else -> "1-2 hours"
        }
    }

    // ============================================================
    // REAL-TIME PRICE ACTION CHECKS
    // ============================================================
    private fun checkPriceAction(currentPrice: Double, analysis: SMCAnalysisResult, candles: List<Candle>) {
        // Check if price entering OB zone
        for (ob in analysis.orderBlocks) {
            if (!ob.isMitigated && ob.strength == com.ngas.smctrader.smc.OBStrength.FRESH) {
                val inZone = when (ob.type) {
                    com.ngas.smctrader.smc.OBType.BULLISH_OB -> currentPrice <= ob.top * 1.002 && currentPrice >= ob.bottom * 0.998
                    com.ngas.smctrader.smc.OBType.BEARISH_OB -> currentPrice >= ob.bottom * 0.998 && currentPrice <= ob.top * 1.002
                }

                if (inZone) {
                    val commentary = Commentary(
                        candleIndex = candles.size - 1,
                        timestamp = System.currentTimeMillis(),
                        hinglishText = when (ob.type) {
                            com.ngas.smctrader.smc.OBType.BULLISH_OB -> "⚡ **Price Bullish OB zone mein aa gayi!** ${formatPrice(currentPrice)} pe. ${formatPrice(ob.bottom)}-${formatPrice(ob.top)} zone hai. **Entry consider karo** SL ${formatPrice(ob.bottom - 10)} ke saath."
                            com.ngas.smctrader.smc.OBType.BEARISH_OB -> "⚡ **Price Bearish OB zone mein aa gayi!** ${formatPrice(currentPrice)} pe. ${formatPrice(ob.bottom)}-${formatPrice(ob.top)} zone hai. **Short entry consider karo** SL ${formatPrice(ob.top + 10)} ke saath."
                        },
                        englishText = "Price entered ${ob.type.name} zone at ${formatPrice(currentPrice)}. Consider entry with appropriate SL.",
                        type = CommentaryType.ENTRY_SIGNAL,
                        priority = Priority.HIGH
                    )
                    emitCommentary(commentary)
                }
            }
        }

        // Check if price approaching SL of open positions
        // (This would need position data from repository)

        // Check if price breaking key levels
        val latestCHoCH = analysis.chochs.lastOrNull()
        if (latestCHoCH != null) {
            val distance = abs(currentPrice - latestCHoCH.price)
            if (distance < 10) { // Within 10 points of CHoCH level
                val commentary = Commentary(
                    candleIndex = candles.size - 1,
                    timestamp = System.currentTimeMillis(),
                    hinglishText = "⚠️ **Price CHoCH level ke paas hai!** ${formatPrice(latestCHoCH.price)} pe CHoCH hua tha. Ab ${formatPrice(currentPrice)} pe - **breakout/retest** ho sakta hai. Alert rehna!",
                    englishText = "Price near CHoCH level at ${formatPrice(latestCHoCH.price)}. Breakout or retest possible. Stay alert!",
                    type = CommentaryType.WARNING,
                    priority = Priority.HIGH
                )
                emitCommentary(commentary)
            }
        }
    }

    private fun emitCommentary(commentary: Commentary) {
        _currentCommentary.value = commentary
        _commentaryHistory.update { history ->
            (history + commentary).takeLast(100)
        }
    }

    // ============================================================
    // FORMATTING HELPERS
    // ============================================================
    private fun formatPrice(price: Double): String {
        return String.format(Locale.US, "%.2f", price)
    }

    private fun formatPercent(ratio: Double): String {
        return String.format(Locale.US, "%.0f%%", ratio * 100)
    }

    private fun formatRatio(ratio: Double): String {
        return String.format(Locale.US, "%.1fx", ratio)
    }

    private fun formatINR(amount: Double): String {
        return String.format(Locale.US, "%,.0f", amount)
    }

    fun getRecentCommentary(limit: Int = 20): List<Commentary> {
        return _commentaryHistory.value.takeLast(limit).reversed()
    }

    fun clearHistory() {
        _commentaryHistory.value = emptyList()
        _currentCommentary.value = null
    }
}