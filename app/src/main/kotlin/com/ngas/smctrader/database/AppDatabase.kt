package com.ngas.smctrader.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.Order
import com.ngas.smctrader.model.Position
import com.ngas.smctrader.model.TradeSetup
import com.ngas.smctrader.smc.CHoCH
import com.ngas.smctrader.smc.CISD
import com.ngas.smctrader.smc.FVG
import com.ngas.smctrader.smc.IFVG
import com.ngas.smctrader.smc.OrderBlock
import com.ngas.smctrader.smc.SMCAnalysisResult
import com.ngas.smctrader.smc.SwingPoint
import com.ngas.smctrader.smc.TradeSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Database(
    entities = [
        OrderEntity::class,
        PositionEntity::class,
        TradeHistoryEntity::class,
        CandleEntity::class,
        SMCAnalysisEntity::class,
        AppSettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun orderDao(): OrderDao
    abstract fun positionDao(): PositionDao
    abstract fun tradeHistoryDao(): TradeHistoryDao
    abstract fun candleDao(): CandleDao
    abstract fun smcAnalysisDao(): SMCAnalysisDao
    abstract fun appSettingsDao(): AppSettingsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ngas_smc_trader.db"
                ).addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            // Initialize default settings
                        }
                    }
                }).build()
                INSTANCE = instance
                instance
            }
        }
    }
// }

// ============================================================
// ENTITIES
// ============================================================

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import com.google.gson.Gson

@Entity(tableName = "orders", indices = [Index("orderId", unique = true)])
data class OrderEntity(
    @PrimaryKey val orderId: String,
    val tradingSymbol: String,
    val symbolToken: String,
    val transactionType: String,
    val exchange: String,
    val orderType: String,
    val productType: String,
    val duration: String,
    val price: Double,
    val triggerPrice: Double,
    val quantity: Int,
    val disclosedQuantity: Int,
    val squareOff: Double,
    val stopLoss: Double,
    val status: String,
    val statusMessage: String,
    val averagePrice: Double,
    val filledQuantity: Int,
    val pendingQuantity: Int,
    val orderDate: String,
    val orderTime: String,
    val variety: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "positions", indices = [Index("tradingSymbol", unique = true)])
data class PositionEntity(
    @PrimaryKey val tradingSymbol: String,
    val symbolToken: String,
    val exchange: String,
    val productType: String,
    val netQty: Int,
    val buyQty: Int,
    val sellQty: Int,
    val buyAmount: Double,
    val sellAmount: Double,
    val ltp: Double,
    val pnl: Double,
    val unrealisedPnL: Double,
    val realisedPnL: Double,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "trade_history", indices = [Index("timestamp")])
data class TradeHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: String,
    val tradingSymbol: String,
    val symbolToken: String,
    val direction: String, // LONG/SHORT
    val entryPrice: Double,
    val exitPrice: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val quantity: Int,
    val pnl: Double,
    val pnlPoints: Double,
    val entryTime: Long,
    val exitTime: Long,
    val durationMinutes: Long,
    val exitReason: String, // SL, TP, MANUAL, SUSPENDED
    val signalType: String,
    val setupJson: String = ""
)

@Entity(tableName = "candles", indices = [Index("symbolToken", "timestamp", unique = true)])
data class CandleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbolToken: String,
    val timestamp: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
    val timeframe: String
)

@Entity(tableName = "smc_analysis")
data class SMCAnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbolToken: String,
    val timestamp: Long,
    val fvgsJson: String,
    val ifvgsJson: String,
    val chochsJson: String,
    val cisdsJson: String,
    val orderBlocksJson: String,
    val swingPointsJson: String,
    val currentTrend: String
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long = System.currentTimeMillis()
// )

// ============================================================
// DAOs
// ============================================================

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Delete
import kotlinx.coroutines.flow.Flow

@Dao
interface OrderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(order: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(orders: List<OrderEntity>)

    @Update
    suspend fun update(order: OrderEntity)

    @Query("SELECT * FROM orders WHERE orderId = :orderId")
    suspend fun getById(orderId: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE tradingSymbol = :symbol ORDER BY timestamp DESC")
    suspend fun getBySymbol(symbol: String): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE status IN ('OPEN', 'PARTIAL') ORDER BY timestamp DESC")
    suspend fun getOpenOrders(): List<OrderEntity>

    @Query("SELECT * FROM orders ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<OrderEntity>

    @Query("DELETE FROM orders WHERE timestamp < :beforeTimestamp")
    suspend fun deleteOld(beforeTimestamp: Long): Int
}

@Dao
interface PositionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(position: PositionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(positions: List<PositionEntity>)

    @Update
    suspend fun update(position: PositionEntity)

    @Query("SELECT * FROM positions WHERE tradingSymbol = :symbol")
    suspend fun getBySymbol(symbol: String): PositionEntity?

    @Query("SELECT * FROM positions WHERE netQty != 0")
    suspend fun getOpenPositions(): List<PositionEntity>

    @Query("SELECT * FROM positions")
    suspend fun getAll(): List<PositionEntity>

    @Query("DELETE FROM positions WHERE tradingSymbol = :symbol")
    suspend fun delete(symbol: String): Int
}

@Dao
interface TradeHistoryDao {
    @Insert
    suspend fun insert(trade: TradeHistoryEntity): Long

    @Query("SELECT * FROM trade_history ORDER BY exitTime DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<TradeHistoryEntity>

    @Query("SELECT * FROM trade_history WHERE exitTime BETWEEN :start AND :end ORDER BY exitTime DESC")
    suspend fun getByDateRange(start: Long, end: Long): List<TradeHistoryEntity>

    @Query("SELECT SUM(pnl) FROM trade_history WHERE exitTime BETWEEN :start AND :end")
    suspend fun getTotalPnL(start: Long, end: Long): Double?

    @Query("SELECT COUNT(*) FROM trade_history WHERE exitTime BETWEEN :start AND :end AND pnl > 0")
    suspend fun getWinningTrades(start: Long, end: Long): Int

    @Query("SELECT COUNT(*) FROM trade_history WHERE exitTime BETWEEN :start AND :end")
    suspend fun getTotalTrades(start: Long, end: Long): Int

    @Query("SELECT AVG(pnl) FROM trade_history WHERE exitTime BETWEEN :start AND :end")
    suspend fun getAveragePnL(start: Long, end: Long): Double?
}

@Dao
interface CandleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(candle: CandleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(candles: List<CandleEntity>)

    @Query("SELECT * FROM candles WHERE symbolToken = :symbolToken AND timeframe = :timeframe ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(symbolToken: String, timeframe: String, limit: Int): List<CandleEntity>

    @Query("SELECT * FROM candles WHERE symbolToken = :symbolToken AND timeframe = :timeframe AND timestamp BETWEEN :start AND :end ORDER BY timestamp ASC")
    suspend fun getByRange(symbolToken: String, timeframe: String, start: Long, end: Long): List<CandleEntity>

    @Query("DELETE FROM candles WHERE symbolToken = :symbolToken AND timeframe = :timeframe AND timestamp < :beforeTimestamp")
    suspend fun deleteOld(symbolToken: String, timeframe: String, beforeTimestamp: Long): Int
}

@Dao
interface SMCAnalysisDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(analysis: SMCAnalysisEntity): Long

    @Query("SELECT * FROM smc_analysis WHERE symbolToken = :symbolToken ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatest(symbolToken: String): SMCAnalysisEntity?

    @Query("SELECT * FROM smc_analysis WHERE symbolToken = :symbolToken ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(symbolToken: String, limit: Int): List<SMCAnalysisEntity>
}

@Dao
interface AppSettingsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setSetting(setting: AppSettingsEntity)

    @Query("SELECT * FROM app_settings WHERE key = :key")
    suspend fun getSetting(key: String): AppSettingsEntity?

    @Query("SELECT value FROM app_settings WHERE key = :key")
    suspend fun getValue(key: String): String?

    @Query("DELETE FROM app_settings WHERE key = :key")
    suspend fun deleteSetting(key: String): Int
// }

// ============================================================
// TYPE CONVERTERS
// ============================================================

import androidx.room.TypeConverter

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromCandleList(candles: List<Candle>?): String? {
        return if (candles != null) gson.toJson(candles) else null
    }

    @TypeConverter
    fun toCandleList(json: String?): List<Candle>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<Candle>>() {}.type) else null
    }

    @TypeConverter
    fun fromFVGList(fvgs: List<FVG>?): String? {
        return if (fvgs != null) gson.toJson(fvgs) else null
    }

    @TypeConverter
    fun toFVGList(json: String?): List<FVG>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<FVG>>() {}.type) else null
    }

    @TypeConverter
    fun fromIFVGList(ifvgs: List<IFVG>?): String? {
        return if (ifvgs != null) gson.toJson(ifvgs) else null
    }

    @TypeConverter
    fun toIFVGList(json: String?): List<IFVG>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<IFVG>>() {}.type) else null
    }

    @TypeConverter
    fun fromCHoCHList(chochs: List<CHoCH>?): String? {
        return if (chochs != null) gson.toJson(chochs) else null
    }

    @TypeConverter
    fun toCHoCHList(json: String?): List<CHoCH>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<CHoCH>>() {}.type) else null
    }

    @TypeConverter
    fun fromCISDList(cisds: List<CISD>?): String? {
        return if (cisds != null) gson.toJson(cisds) else null
    }

    @TypeConverter
    fun toCISDList(json: String?): List<CISD>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<CISD>>() {}.type) else null
    }

    @TypeConverter
    fun fromOrderBlockList(obs: List<OrderBlock>?): String? {
        return if (obs != null) gson.toJson(obs) else null
    }

    @TypeConverter
    fun toOrderBlockList(json: String?): List<OrderBlock>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<OrderBlock>>() {}.type) else null
    }

    @TypeConverter
    fun fromSwingPointList(swings: List<SwingPoint>?): String? {
        return if (swings != null) gson.toJson(swings) else null
    }

    @TypeConverter
    fun toSwingPointList(json: String?): List<SwingPoint>? {
        return if (json != null) gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<SwingPoint>>() {}.type) else null
    }

    @TypeConverter
    fun fromTradeSignal(signal: TradeSignal?): String? {
        return if (signal != null) gson.toJson(signal) else null
    }

    @TypeConverter
    fun toTradeSignal(json: String?): TradeSignal? {
        return if (json != null) gson.fromJson(json, TradeSignal::class.java) else null
    }

    @TypeConverter
    fun fromTradeSetup(setup: TradeSetup?): String? {
        return if (setup != null) gson.toJson(setup) else null
    }

    @TypeConverter
    fun toTradeSetup(json: String?): TradeSetup? {
        return if (json != null) gson.fromJson(json, TradeSetup::class.java) else null
    }
}