package com.ngas.smctrader.model

import kotlinx.serialization.Serializable

@Serializable
data class Candle(
    val timestamp: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
    val timeframe: String = "5m"
) {
    val bodySize: Double
        get() = abs(close - open)

    val isBullish: Boolean
        get() = close > open

    val isBearish: Boolean
        get() = close < open

    val upperWick: Double
        get() = high - maxOf(open, close)

    val lowerWick: Double
        get() = minOf(open, close) - low

    val range: Double
        get() = high - low

    fun toString(): String {
        return "Candle(time=${timestamp}, O=$open, H=$high, L=$low, C=$close, V=$volume)"
    }
}

@Serializable
data class LiveFeed(
    val token: String,
    val ltp: Double,
    val ltq: Int,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
    val timestamp: Long,
    val bidPrice: Double = 0.0,
    val askPrice: Double = 0.0,
    val bidQty: Int = 0,
    val askQty: Int = 0
) {
    fun toCandle(): Candle {
        return Candle(
            timestamp = timestamp,
            open = open,
            high = high,
            low = low,
            close = ltp,
            volume = volume
        )
    }
}

@Serializable
data class OrderResponse(
    val status: Boolean,
    val message: String,
    val errorcode: String?,
    val data: OrderData?
)

@Serializable
data class OrderData(
    val orderid: String
)

@Serializable
data class Order(
    val orderid: String,
    val tradingsymbol: String,
    val symboltoken: String,
    val transactiontype: String,
    val exchange: String,
    val ordertype: String,
    val producttype: String,
    val duration: String,
    val price: Double,
    val triggerprice: Double,
    val quantity: Int,
    val disclosedquantity: Int,
    val squareoff: Double,
    val stoploss: Double,
    val status: String,
    val statusmessage: String,
    val averageprice: Double,
    val filledquantity: Int,
    val pendingquantity: Int,
    val orderdate: String,
    val ordertime: String,
    val variety: String
)

@Serializable
data class Position(
    val tradingsymbol: String,
    val symboltoken: String,
    val exchange: String,
    val producttype: String,
    val netqty: Int,
    val buyqty: Int,
    val sellqty: Int,
    val buyamount: Double,
    val sellamount: Double,
    val ltp: Double,
    val pnl: Double,
    val unrealisedpnl: Double,
    val realisedpnl: Double
)

@Serializable
data class SessionToken(
    val jwtToken: String,
    val refreshToken: String,
    val feedToken: String,
    val userId: String
)

@Serializable
data class OptionChainItem(
    val strikePrice: Double,
    val callToken: String,
    val putToken: String,
    val callSymbol: String,
    val putSymbol: String,
    val callLtp: Double,
    val putLtp: Double,
    val callOi: Long,
    val putOi: Long,
    val callVolume: Long,
    val putVolume: Long,
    val callIv: Double,
    val putIv: Double
)

@Serializable
data class TokenMapping(
    val symbol: String,
    val token: String,
    val exchange: String,
    val expiry: String,
    val strike: Double,
    val optionType: String // "CE" or "PE"
)

enum class Direction {
    LONG, SHORT
}

enum class OrderType {
    MARKET, LIMIT, SL, SL_M
}

enum class TransactionType {
    BUY, SELL
}

enum class ProductType {
    CARRYFORWARD, INTRADAY
}

enum class OrderStatus {
    OPEN, COMPLETE, REJECTED, CANCELLED, PARTIAL
}

enum class Timeframe {
    MIN_1("1m"), MIN_5("5m"), MIN_15("15m"), HOUR_1("1h"), DAY_1("1d");

    val value: String
    Timeframe(this.value)
}

data class TradeSetup(
    val entryPrice: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val riskRewardRatio: Double,
    val positionSize: Int,
    val direction: Direction,
    val slType: SLType,
    val tpType: TPType,
    val symbol: String,
    val token: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class SLType {
    FIXED, ATR_BASED, STRUCTURE_BASED
}

enum class TPType {
    FIXED, RRR_BASED, NEXT_OB_BASED
}