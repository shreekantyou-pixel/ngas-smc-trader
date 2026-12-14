package com.ngas.smctrader.smc

import com.ngas.smctrader.model.Candle
import kotlinx.serialization.Serializable

@Serializable
enum class FVGType {
    BULLISH_FVG, BEARISH_FVG
}

@Serializable
data class FVG(
    val type: FVGType,
    val top: Double,
    val bottom: Double,
    val candleIndex: Int,
    val isFilled: Boolean = false,
    val mitigationCandleIndex: Int? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    val midPrice: Double
        get() = (top + bottom) / 2

    val height: Double
        get() = abs(top - bottom)

    fun containsPrice(price: Double): Boolean {
        return price >= bottom && price <= top
    }

    fun isMitigated(currentPrice: Double): Boolean {
        return when (type) {
            FVGType.BULLISH_FVG -> currentPrice <= bottom
            FVGType.BEARISH_FVG -> currentPrice >= top
        }
    }
}

@Serializable
enum class IFVGType {
    BULLISH_IFVG, BEARISH_IFVG
}

@Serializable
data class IFVG(
    val originalFVG: FVG,
    val type: IFVGType,
    val flipCandleIndex: Int,
    val timestamp: Long = System.currentTimeMillis()
) {
    val top: Double
        get() = originalFVG.top

    val bottom: Double
        get() = originalFVG.bottom

    val midPrice: Double
        get() = (top + bottom) / 2
}

@Serializable
enum class CHoCHType {
    BULLISH_CHOCH, BEARISH_CHOCH
}

@Serializable
data class CHoCH(
    val type: CHoCHType,
    val candleIndex: Int,
    val price: Double,
    val previousStructure: MarketStructure,
    val timestamp: Long = System.currentTimeMillis()
) {
    val isBullish: Boolean
        get() = type == CHoCHType.BULLISH_CHOCH
}

@Serializable
enum class MarketStructure {
    HIGHER_HIGH, HIGHER_LOW, LOWER_HIGH, LOWER_LOW
}

@Serializable
data class SwingPoint(
    val index: Int,
    val price: Double,
    val type: SwingType,
    val candle: Candle
)

enum class SwingType {
    HIGH, LOW
}

@Serializable
enum class CISDType {
    BULLISH_CISD, BEARISH_CISD
}

@Serializable
data class CISD(
    val type: CISDType,
    val candleIndex: Int,
    val triggerPrice: Double,
    val bodySize: Double,
    val isStrong: Boolean,
    val avgBodySize: Double,
    val timestamp: Long = System.currentTimeMillis()
) {
    val isBullish: Boolean
        get() = type == CISDType.BULLISH_CISD
}

@Serializable
enum class OBType {
    BULLISH_OB, BEARISH_OB
}

@Serializable
enum class OBStrength {
    FRESH, TESTED, MITIGATED
}

@Serializable
data class OrderBlock(
    val type: OBType,
    val top: Double,
    val bottom: Double,
    val candleIndex: Int,
    val isMitigated: Boolean = false,
    val strength: OBStrength = OBStrength.FRESH,
    val testCount: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
) {
    val midPrice: Double
        get() = (top + bottom) / 2

    val height: Double
        get() = abs(top - bottom)

    fun containsPrice(price: Double): Boolean {
        return price >= bottom && price <= top
    }

    fun isPriceReached(currentPrice: Double): Boolean {
        return when (type) {
            OBType.BULLISH_OB -> currentPrice <= top && currentPrice >= bottom
            OBType.BEARISH_OB -> currentPrice >= bottom && currentPrice <= top
        }
    }

    fun isMitigatedByPrice(currentPrice: Double): Boolean {
        return when (type) {
            OBType.BULLISH_OB -> currentPrice < bottom
            OBType.BEARISH_OB -> currentPrice > top
        }
    }

    copy fun withStrength(newStrength: OBStrength) = copy(strength = newStrength)
    copy fun withTestCount(newCount: Int) = copy(testCount = newCount)
    copy fun withMitigated(mitigated: Boolean) = copy(isMitigated = mitigated)
}

@Serializable
data class SMCAnalysisResult(
    val fvgs: List<FVG> = emptyList(),
    val ifvgs: List<IFVG> = emptyList(),
    val chochs: List<CHoCH> = emptyList(),
    val cisds: List<CISD> = emptyList(),
    val orderBlocks: List<OrderBlock> = emptyList(),
    val swingPoints: List<SwingPoint> = emptyList(),
    val currentTrend: TrendDirection = TrendDirection.NEUTRAL,
    val timestamp: Long = System.currentTimeMillis()
)

enum class TrendDirection {
    BULLISH, BEARISH, NEUTRAL
}

@Serializable
data class TradeSignal(
    val direction: Direction,
    val entryPrice: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val signalType: SignalType,
    val confidence: Double, // 0.0 to 1.0
    val reason: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class Direction {
    LONG, SHORT
}

enum class SignalType {
    OB_TOUCH_CHOCH_CONFIRM,
    FVG_RETEST,
    IFVG_SUPPORT_RESISTANCE,
    CISD_REVERSAL,
    BREAKOUT
}