package com.ngas.smctrader.api

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.LiveFeed
import com.ngas.smctrader.model.TokenMapping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class NSEApiClient {

    private val TAG = "NSEApiClient"
    private val BASE_URL = "https://api.nseindia.com/"

    private val gson = GsonBuilder().setLenient().create()
    private val okHttpClient: OkHttpClient

    private var webSocket: WebSocket? = null
    private val liveFeedChannel = Channel<LiveFeed>(1000)
    private val connectionState = MutableStateFlow<ConnectionState>(ConnectionState.DISCONNECTED)
    private var cookies = ""

    val connectionStateFlow = connectionState.asStateFlow()
    val liveFeedFlow = liveFeedChannel.receiveAsFlow()

    enum class ConnectionState {
        DISCONNECTED, CONNECTING, CONNECTED, ERROR
    }

    // NSE Instrument tokens (common ones)
    companion object {
        const val NIFTY_50_TOKEN = "256265"
        const val BANKNIFTY_TOKEN = "260105"
        const val FINNIFTY_TOKEN = "260106"
        const val MIDCPNIFTY_TOKEN = "260107"

        // NSE Option tokens format: NIFTY<YY><MON><STRIKE><CE/PE>
        // Example: NIFTY24DEC24000CE
    }

    init {
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .cookieJar(object : okhttp3.CookieJar {
                override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) {
                    this@NSEApiClient.cookies = cookies.joinToString("; ") { "${it.name}=${it.value}" }
                }

                override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> {
                    return if (cookies.isNotEmpty()) {
                        cookies.split("; ").map { pair ->
                            val (name, value) = pair.split("=")
                            okhttp3.Cookie.Builder()
                                .name(name)
                                .value(value)
                                .domain("nseindia.com")
                                .build()
                        }
                    } else emptyList()
                }
            })
            .build()

        // Initialize session by hitting NSE homepage
        initializeSession()
    }

    private fun initializeSession() {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try {
                val request = Request.Builder()
                    .url("https://www.nseindia.com")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .build()
                okHttpClient.newCall(request).execute().use { _.close() }
                Thread.sleep(1000)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    // ============================================================
    // MARKET DATA - REST API
    // ============================================================
    suspend fun getLTP(symbol: String): Result<Double> {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            try {
                // NSE quote API
                val url = "https://www.nseindia.com/api/quote-equity?symbol=$symbol"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                    .header("Accept", "application/json")
                    .header("Referer", "https://www.nseindia.com/get-quotes/equity?symbol=$symbol")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) return@withContext Result.failure(Exception("HTTP ${response.code}"))

                val json = response.body?.string() ?: return@withContext Result.failure(Exception("Empty response"))
                val data = gson.fromJson(json, Map::class.java)

                val priceInfo = data["priceInfo"] as? Map<String, Any>
                val ltp = priceInfo?.get("lastPrice") as? Number
                if (ltp != null) {
                    Result.success(ltp.toDouble())
                } else {
                    Result.failure(Exception("LTP not found in response"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun getIndexLTP(indexSymbol: String): Result<Double> {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            try {
                val url = "https://www.nseindia.com/api/equityStockIndices?index=$indexSymbol"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                    .header("Accept", "application/json")
                    .header("Referer", "https://www.nseindia.com/market-data/live-equity-market")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) return@withContext Result.failure(Exception("HTTP ${response.code}"))

                val json = response.body?.string() ?: return@withContext Result.failure(Exception("Empty response"))
                val data = gson.fromJson(json, Map::class.java)

                val dataList = data["data"] as? List<Any>
                val firstStock = dataList?.firstOrNull() as? Map<String, Any>
                val ltp = firstStock?.get("lastPrice") as? Number

                if (ltp != null) {
                    Result.success(ltp.toDouble())
                } else {
                    Result.failure(Exception("Index LTP not found"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun getHistoricalCandles(
        symbol: String,
        interval: String = "5minute",
        days: Int = 7
    ): Result<List<Candle>> {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            try {
                val toDate = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
                val fromDate = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(
                    Date(System.currentTimeMillis() - days * 24L * 60 * 60 * 1000)
                )

                val url = "https://www.nseindia.com/api/historical/cm/equity?symbol=$symbol&from=$fromDate&to=$toDate"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                    .header("Accept", "application/json")
                    .header("Referer", "https://www.nseindia.com/get-quotes/equity?symbol=$symbol")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) return@withContext Result.failure(Exception("HTTP ${response.code}"))

                val json = response.body?.string() ?: return@withContext Result.failure(Exception("Empty response"))
                val data = gson.fromJson(json, Map::class.java)

                val candlesData = data["data"] as? List<Map<String, Any>>
                val candles = candlesData?.mapNotNull { row ->
                    try {
                        val dateStr = row["CH_TIMESTAMP"] as? String ?: row["TIMESTAMP"] as? String
                        val timestamp = SimpleDateFormat("dd-MMM-yyyy", Locale.US).parse(dateStr)?.time ?: 0
                        Candle(
                            timestamp = timestamp,
                            open = (row["CH_OPENING_PRICE"] as? Number ?: row["OPEN"] as? Number)?.toDouble() ?: 0.0,
                            high = (row["CH_TRADE_HIGH_PRICE"] as? Number ?: row["HIGH"] as? Number)?.toDouble() ?: 0.0,
                            low = (row["CH_TRADE_LOW_PRICE"] as? Number ?: row["LOW"] as? Number)?.toDouble() ?: 0.0,
                            close = (row["CH_CLOSING_PRICE"] as? Number ?: row["CLOSE"] as? Number)?.toDouble() ?: 0.0,
                            volume = (row["CH_TOT_TRADED_QTY"] as? Number ?: row["VOLUME"] as? Number)?.toLong() ?: 0,
                            timeframe = interval
                        )
                    } catch (e: Exception) {
                        null
                    }
                } ?: emptyList()

                Result.success(candles.sortedBy { it.timestamp })
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun getOptionChain(symbol: String = "NIFTY"): Result<List<TokenMapping>> {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            try {
                val url = "https://www.nseindia.com/api/option-chain-indices?symbol=$symbol"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                    .header("Accept", "application/json")
                    .header("Referer", "https://www.nseindia.com/option-chain")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) return@withContext Result.failure(Exception("HTTP ${response.code}"))

                val json = response.body?.string() ?: return@withContext Result.failure(Exception("Empty response"))
                val data = gson.fromJson(json, Map::class.java)

                val records = data["records"] as? Map<String, Any>
                val expiryDates = records?.get("expiryDates") as? List<String>
                val currentExpiry = expiryDates?.firstOrNull() ?: return@withContext Result.failure(Exception("No expiry found"))

                val mappings = mutableListOf<TokenMapping>()

                val dataList = records?.get("data") as? List<Map<String, Any>>
                dataList?.forEach { item ->
                    val strikePrice = (item["strikePrice"] as? Number)?.toDouble() ?: 0.0

                    // Call option
                    val ce = item["CE"] as? Map<String, Any>
                    ce?.let {
                        val token = (it["underlying"] as? String) ?: ""
                        val symbolName = (it["identifier"] as? String) ?: ""
                        val ltp = (it["lastPrice"] as? Number)?.toDouble() ?: 0.0
                        val oi = (it["openInterest"] as? Number)?.toLong() ?: 0
                        val volume = (it["totalTradedVolume"] as? Number)?.toLong() ?: 0
                        val iv = (it["impliedVolatility"] as? Number)?.toDouble() ?: 0.0

                        mappings.add(TokenMapping(
                            symbol = symbolName,
                            token = token,
                            exchange = "NSE",
                            expiry = currentExpiry,
                            strike = strikePrice,
                            optionType = "CE"
                        ))
                    }

                    // Put option
                    val pe = item["PE"] as? Map<String, Any>
                    pe?.let {
                        val token = (it["underlying"] as? String) ?: ""
                        val symbolName = (it["identifier"] as? String) ?: ""
                        val ltp = (it["lastPrice"] as? Number)?.toDouble() ?: 0.0
                        val oi = (it["openInterest"] as? Number)?.toLong() ?: 0
                        val volume = (it["totalTradedVolume"] as? Number)?.toLong() ?: 0
                        val iv = (it["impliedVolatility"] as? Number)?.toDouble() ?: 0.0

                        mappings.add(TokenMapping(
                            symbol = symbolName,
                            token = token,
                            exchange = "NSE",
                            expiry = currentExpiry,
                            strike = strikePrice,
                            optionType = "PE"
                        ))
                    }
                }

                Result.success(mappings)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    // ============================================================
    // WEBSOCKET FOR LIVE DATA (NSE doesn't provide public WS, using polling fallback)
    // ============================================================
    fun startLivePolling(symbols: List<String>, intervalMs: Long = 3000) {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            connectionState.value = ConnectionState.CONNECTED
            while (true) {
                for (symbol in symbols) {
                    getLTP(symbol).onSuccess { ltp =>
                        val feed = LiveFeed(
                            token = symbol,
                            ltp = ltp,
                            ltq = 0,
                            open = ltp,
                            high = ltp,
                            low = ltp,
                            close = ltp,
                            volume = 0,
                            timestamp = System.currentTimeMillis()
                        )
                        liveFeedChannel.trySend(feed)
                    }
                }
                kotlinx.coroutines.delay(intervalMs)
            }
        }
    }

    fun stopLivePolling() {
        connectionState.value = ConnectionState.DISCONNECTED
    }

    // ============================================================
    // UTILITY
    // ============================================================
    fun getNiftyToken(): String = NIFTY_50_TOKEN
    fun getBankNiftyToken(): String = BANKNIFTY_TOKEN
    fun getFinniftyToken(): String = FINNIFTY_TOKEN
}