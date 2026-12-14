package com.ngas.smctrader.api

import android.util.Log
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.model.LiveFeed
import com.ngas.smctrader.model.Order
import com.ngas.smctrader.model.Position
import com.ngas.smctrader.model.SessionToken
import com.ngas.smctrader.model.TokenMapping
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class AngelOneApiClient(
    private val apiKey: String,
    private val clientId: String,
    private val password: String,
    private val totpSecret: String
) {

    private val TAG = "AngelOneApiClient"
    private val BASE_URL = "https://apiconnect.angelbroking.com/"

    private val gson = GsonBuilder().setLenient().create()
    private val retrofit: Retrofit
    private val apiService: AngelOneApiService
    private val okHttpClient: OkHttpClient

    private var sessionToken: SessionToken? = null
    private var webSocket: WebSocket? = null
    private val liveFeedChannel = Channel<LiveFeed>(1000)
    private val connectionState = MutableStateFlow<ConnectionState>(ConnectionState.DISCONNECTED)

    val connectionStateFlow = connectionState.asStateFlow()
    val liveFeedFlow = liveFeedChannel.receiveAsFlow()

    enum class ConnectionState {
        DISCONNECTED, CONNECTING, CONNECTED, ERROR
    }

    init {
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        retrofit = Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()

        apiService = retrofit.create(AngelOneApiService::class.java)
    }

    // ============================================================
    // AUTHENTICATION
    // ============================================================
    suspend fun login(): Result<SessionToken> {
        try {
            val totp = generateTOTP(totpSecret)
            val request = LoginRequest(clientCode = clientId, password = password, totp = totp)
            val response = apiService.login(request).await()

            if (response.isSuccessful && response.body()?.status == true) {
                val data = response.body()!!.data!!
                sessionToken = SessionToken(
                    jwtToken = data.jwtToken,
                    refreshToken = data.refreshToken,
                    feedToken = data.feedToken,
                    userId = clientId
                )
                Log.d(TAG, "Login successful")
                return Result.success(sessionToken!!)
            } else {
                val error = response.body()?.message ?: response.errorBody()?.string() ?: "Unknown error"
                Log.e(TAG, "Login failed: $error")
                return Result.failure(Exception(error))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Login exception", e)
            return Result.failure(e)
        }
    }

    private fun generateTOTP(secret: String): String {
        // Simple TOTP generation (in production, use a proper TOTP library)
        val time = System.currentTimeMillis() / 1000 / 30
        // This is a placeholder - use a proper TOTP implementation
        return String.format(Locale.US, "%06d", (time % 1000000).toLong())
    }

    private fun getAuthHeaders(): Map<String, String> {
        val token = sessionToken?.jwtToken ?: ""
        return mapOf(
            "Authorization" to "Bearer $token",
            "X-Client-ID" to clientId,
            "X-Private-Key" to apiKey,
            "Content-Type" to "application/json",
            "Accept" to "application/json"
        )
    }

    // ============================================================
    // MARKET DATA
    // ============================================================
    suspend fun getLTP(exchange: String, symbolToken: String): Result<Double> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.getLTP(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!,
                exchange = exchange,
                symbolToken = symbolToken
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                return Result.success(response.body()!!.data!!.ltp)
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to get LTP"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    suspend fun getHistoricalCandles(
        exchange: String,
        symbolToken: String,
        interval: String,
        fromDate: String,
        toDate: String
    ): Result<List<Candle>> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.getCandleData(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!,
                exchange = exchange,
                symbolToken = symbolToken,
                interval = interval,
                fromDate = fromDate,
                toDate = toDate
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                val rawData = response.body()!!.data ?: emptyList()
                val candles = rawData.mapNotNull { row ->
                    if (row.size >= 6) {
                        try {
                            Candle(
                                timestamp = (row[0] as Long),
                                open = (row[1] as Double),
                                high = (row[2] as Double),
                                low = (row[3] as Double),
                                close = (row[4] as Double),
                                volume = (row[5] as Long)
                            )
                        } catch (e: Exception) {
                            null
                        }
                    } else null
                }
                return Result.success(candles)
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to get candles"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    suspend fun getOptionChain(exchange: String, symbolToken: String, expiry: String): Result<List<TokenMapping>> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.getOptionChain(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!,
                exchange = exchange,
                symbolToken = symbolToken,
                expiry = expiry
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                val ocData = response.body()!!.data
                val mappings = mutableListOf<TokenMapping>()

                ocData?.oc?.forEach { item ->
                    item.callOption?.let { call ->
                        mappings.add(TokenMapping(
                            symbol = call.symbol,
                            token = call.token,
                            exchange = exchange,
                            expiry = expiry,
                            strike = item.strikePrice,
                            optionType = "CE"
                        ))
                    }
                    item.putOption?.let { put ->
                        mappings.add(TokenMapping(
                            symbol = put.symbol,
                            token = put.token,
                            exchange = exchange,
                            expiry = expiry,
                            strike = item.strikePrice,
                            optionType = "PE"
                        ))
                    }
                }
                return Result.success(mappings)
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to get option chain"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    // ============================================================
    // ORDER MANAGEMENT
    // ============================================================
    suspend fun placeOrder(request: PlaceOrderRequest): Result<Order> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.placeOrder(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!,
                request = request
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                val orderId = response.body()!!.data!!.orderid
                return Result.success(Order(
                    orderid = orderId,
                    tradingsymbol = request.tradingsymbol,
                    symboltoken = request.symboltoken,
                    transactiontype = request.transactiontype,
                    exchange = request.exchange,
                    ordertype = request.ordertype,
                    producttype = request.producttype,
                    duration = request.duration,
                    price = request.price,
                    triggerprice = request.triggerprice,
                    quantity = request.quantity,
                    disclosedquantity = request.disclosedquantity,
                    squareoff = request.squareoff,
                    stoploss = request.stoploss,
                    status = "OPEN",
                    statusmessage = "Order placed",
                    averageprice = 0.0,
                    filledquantity = 0,
                    pendingquantity = request.quantity,
                    orderdate = getCurrentDate(),
                    ordertime = getCurrentTime(),
                    variety = request.variety
                ))
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to place order"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    suspend fun modifyOrder(request: ModifyOrderRequest): Result<Order> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.modifyOrder(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!,
                request = request
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                return Result.success(Order(
                    orderid = response.body()!!.data!!.orderid,
                    tradingsymbol = "",
                    symboltoken = "",
                    transactiontype = "",
                    exchange = "",
                    ordertype = request.ordertype,
                    producttype = request.producttype,
                    duration = request.duration,
                    price = request.price,
                    triggerprice = request.triggerprice,
                    quantity = request.quantity,
                    disclosedquantity = 0,
                    squareoff = 0.0,
                    stoploss = 0.0,
                    status = "MODIFIED",
                    statusmessage = "Order modified",
                    averageprice = 0.0,
                    filledquantity = 0,
                    pendingquantity = request.quantity,
                    orderdate = getCurrentDate(),
                    ordertime = getCurrentTime(),
                    variety = request.variety
                ))
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to modify order"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    suspend fun cancelOrder(variety: String, orderId: String): Result<Boolean> {
        try {
            val headers = getAuthHeaders()
            val request = CancelOrderRequest(variety = variety, orderid = orderId)
            val response = apiService.cancelOrder(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!,
                request = request
            ).await()

            return Result.success(response.isSuccessful && response.body()?.status == true)
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    suspend fun getOrderBook(): Result<List<Order>> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.getOrderBook(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                val orders = response.body()!!.data?.map { apiOrder ->
                    Order(
                        orderid = apiOrder.orderid,
                        tradingsymbol = apiOrder.tradingsymbol,
                        symboltoken = apiOrder.symboltoken,
                        transactiontype = apiOrder.transactiontype,
                        exchange = apiOrder.exchange,
                        ordertype = apiOrder.ordertype,
                        producttype = apiOrder.producttype,
                        duration = apiOrder.duration,
                        price = apiOrder.price,
                        triggerprice = apiOrder.triggerprice,
                        quantity = apiOrder.quantity,
                        disclosedquantity = apiOrder.disclosedquantity,
                        squareoff = apiOrder.squareoff,
                        stoploss = apiOrder.stoploss,
                        status = apiOrder.status,
                        statusmessage = apiOrder.statusmessage,
                        averageprice = apiOrder.averageprice,
                        filledquantity = apiOrder.filledquantity,
                        pendingquantity = apiOrder.pendingquantity,
                        orderdate = apiOrder.orderdate,
                        ordertime = apiOrder.ordertime,
                        variety = apiOrder.variety
                    )
                } ?: emptyList()
                return Result.success(orders)
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to get order book"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    suspend fun getPositions(): Result<List<Position>> {
        try {
            val headers = getAuthHeaders()
            val response = apiService.getPositions(
                authToken = headers["Authorization"]!!,
                clientId = headers["X-Client-ID"]!!,
                apiKey = headers["X-Private-Key"]!!
            ).await()

            if (response.isSuccessful && response.body()?.status == true) {
                val positions = response.body()!!.data?.map { apiPos ->
                    Position(
                        tradingsymbol = apiPos.tradingsymbol,
                        symboltoken = apiPos.symboltoken,
                        exchange = apiPos.exchange,
                        producttype = apiPos.producttype,
                        netqty = apiPos.netqty,
                        buyqty = apiPos.buyqty,
                        sellqty = apiPos.sellqty,
                        buyamount = apiPos.buyamount,
                        sellamount = apiPos.sellamount,
                        ltp = apiPos.ltp,
                        pnl = apiPos.pnl,
                        unrealisedpnl = apiPos.unrealisedpnl,
                        realisedpnl = apiPos.realisedpnl
                    )
                } ?: emptyList()
                return Result.success(positions)
            }
            return Result.failure(Exception(response.body()?.message ?: "Failed to get positions"))
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    // ============================================================
    // WEBSOCKET FOR LIVE DATA
    // ============================================================
    fun connectWebSocket(tokens: List<String>) {
        if (webSocket != null) {
            webSocket?.close(1000, "Reconnecting")
        }

        connectionState.value = ConnectionState.CONNECTING

        val feedToken = sessionToken?.feedToken ?: ""
        val url = "wss://smartapisocket.angelbroking.com/smart-stream?feed_token=$feedToken&client_code=$clientId"

        val request = Request.Builder().url(url).build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket connected")
                connectionState.postValue(ConnectionState.CONNECTED)

                // Subscribe to tokens
                val subscribeMsg = gson.toJson(mapOf(
                    "action" to "subscribe",
                    "params" to mapOf(
                        "mode" to "FULL",
                        "tokenList" to mapOf("MCX" to tokens)
                    )
                ))
                webSocket.send(subscribeMsg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = gson.fromJson(text, Map::class.java)
                    if (json["type"] == "feed" || json["type"] == "ltp") {
                        val data = json["data"] as Map<String, Any>
                        val token = data["tk"] as String
                        val ltp = (data["ltp"] as Number).toDouble()
                        val ltq = (data["ltq"] as Number).toInt()
                        val open = (data["o"] as Number).toDouble()
                        val high = (data["h"] as Number).toDouble()
                        val low = (data["l"] as Number).toDouble()
                        val close = (data["c"] as Number).toDouble()
                        val volume = (data["v"] as Number).toLong()
                        val timestamp = (data["ts"] as Number).toLong()

                        val feed = LiveFeed(
                            token = token,
                            ltp = ltp,
                            ltq = ltq,
                            open = open,
                            high = high,
                            low = low,
                            close = close,
                            volume = volume,
                            timestamp = timestamp
                        )
                        liveFeedChannel.trySend(feed)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing WebSocket message", e)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                // Binary messages not handled
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closing: $code $reason")
                webSocket.close(1000, "Client closing")
                connectionState.postValue(ConnectionState.DISCONNECTED)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket error", t)
                connectionState.postValue(ConnectionState.ERROR)
                // Attempt reconnection after 5 seconds
                CoroutineScope(Dispatchers.IO).launch {
                    kotlinx.coroutines.delay(5000)
                    connectWebSocket(tokens)
                }
            }
        })
    }

    fun disconnectWebSocket() {
        webSocket?.close(1000, "User disconnected")
        webSocket = null
        connectionState.value = ConnectionState.DISCONNECTED
    }

    // ============================================================
    // UTILITY
    // ============================================================
    fun getSessionToken(): SessionToken? = sessionToken

    fun isLoggedIn(): Boolean = sessionToken != null

    fun logout() {
        disconnectWebSocket()
        sessionToken = null
    }

    private fun getCurrentDate(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun getCurrentTime(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    }
}