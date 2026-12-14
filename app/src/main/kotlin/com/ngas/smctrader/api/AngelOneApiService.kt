package com.ngas.smctrader.api

import com.google.gson.annotations.SerializedName
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface AngelOneApiService {

    @POST("rest/auth/angelbroking/user/v1/loginByPassword")
    fun login(@Body request: LoginRequest): Call<LoginResponse>

    @POST("rest/auth/angelbroking/user/v1/getToken")
    fun getToken(@Body request: TokenRequest): Call<TokenResponse>

    @GET("rest/secure/angelbroking/order/v1/getOrderBook")
    fun getOrderBook(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String
    ): Call<OrderBookResponse>

    @GET("rest/secure/angelbroking/order/v1/getPosition")
    fun getPositions(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String
    ): Call<PositionResponse>

    @POST("rest/secure/angelbroking/order/v1/placeOrder")
    fun placeOrder(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String,
        @Body request: PlaceOrderRequest
    ): Call<PlaceOrderResponse>

    @POST("rest/secure/angelbroking/order/v1/modifyOrder")
    fun modifyOrder(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String,
        @Body request: ModifyOrderRequest
    ): Call<ModifyOrderResponse>

    @POST("rest/secure/angelbroking/order/v1/cancelOrder")
    fun cancelOrder(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String,
        @Body request: CancelOrderRequest
    ): Call<CancelOrderResponse>

    @GET("rest/secure/angelbroking/marketdata/v1/getLTP")
    fun getLTP(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String,
        @Query("exchange") exchange: String,
        @Query("symboltoken") symbolToken: String
    ): Call<LTPResponse>

    @GET("rest/secure/angelbroking/marketdata/v1/optionChain")
    fun getOptionChain(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String,
        @Query("exchange") exchange: String,
        @Query("symboltoken") symbolToken: String,
        @Query("expiry") expiry: String
    ): Call<OptionChainResponse>

    @GET("rest/secure/angelbroking/marketdata/v1/getCandleData")
    fun getCandleData(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String,
        @Query("exchange") exchange: String,
        @Query("symboltoken") symbolToken: String,
        @Query("interval") interval: String,
        @Query("fromdate") fromDate: String,
        @Query("todate") toDate: String
    ): Call<CandleDataResponse>

    @GET("rest/secure/angelbroking/user/v1/getProfile")
    fun getProfile(
        @Header("Authorization") authToken: String,
        @Header("X-Client-ID") clientId: String,
        @Header("X-Private-Key") apiKey: String
    ): Call<ProfileResponse>
}

// Request/Response Models
data class LoginRequest(
    @SerializedName("clientcode") val clientCode: String,
    @SerializedName("password") val password: String,
    @SerializedName("totp") val totp: String
)

data class LoginResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorCode: String?,
    @SerializedName("data") val data: LoginData?
)

data class LoginData(
    @SerializedName("jwtToken") val jwtToken: String,
    @SerializedName("refreshToken") val refreshToken: String,
    @SerializedName("feedToken") val feedToken: String
)

data class TokenRequest(
    @SerializedName("refreshToken") val refreshToken: String
)

data class TokenResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("data") val data: TokenData?
)

data class TokenData(
    @SerializedName("jwtToken") val jwtToken: String
)

data class PlaceOrderRequest(
    @SerializedName("variety") val variety: String = "NORMAL",
    @SerializedName("tradingsymbol") val tradingsymbol: String,
    @SerializedName("symboltoken") val symboltoken: String,
    @SerializedName("transactiontype") val transactiontype: String,
    @SerializedName("exchange") val exchange: String = "MCX",
    @SerializedName("ordertype") val ordertype: String,
    @SerializedName("producttype") val producttype: String = "CARRYFORWARD",
    @SerializedName("duration") val duration: String = "DAY",
    @SerializedName("price") val price: Double,
    @SerializedName("squareoff") val squareoff: Double,
    @SerializedName("stoploss") val stoploss: Double,
    @SerializedName("quantity") val quantity: Int,
    @SerializedName("triggerprice") val triggerprice: Double,
    @SerializedName("disclosedquantity") val disclosedquantity: Int = 0
)

data class PlaceOrderResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: OrderData?
)

data class OrderData(
    @SerializedName("orderid") val orderid: String
)

data class ModifyOrderRequest(
    @SerializedName("variety") val variety: String,
    @SerializedName("orderid") val orderid: String,
    @SerializedName("ordertype") val ordertype: String,
    @SerializedName("producttype") val producttype: String,
    @SerializedName("duration") val duration: String,
    @SerializedName("price") val price: Double,
    @SerializedName("quantity") val quantity: Int,
    @SerializedName("triggerprice") val triggerprice: Double
)

data class ModifyOrderResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: OrderData?
)

data class CancelOrderRequest(
    @SerializedName("variety") val variety: String,
    @SerializedName("orderid") val orderid: String
)

data class CancelOrderResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: OrderData?
)

data class OrderBookResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: List<ApiOrder>?
)

data class ApiOrder(
    @SerializedName("orderid") val orderid: String,
    @SerializedName("tradingsymbol") val tradingsymbol: String,
    @SerializedName("symboltoken") val symboltoken: String,
    @SerializedName("transactiontype") val transactiontype: String,
    @SerializedName("exchange") val exchange: String,
    @SerializedName("ordertype") val ordertype: String,
    @SerializedName("producttype") val producttype: String,
    @SerializedName("duration") val duration: String,
    @SerializedName("price") val price: Double,
    @SerializedName("triggerprice") val triggerprice: Double,
    @SerializedName("quantity") val quantity: Int,
    @SerializedName("disclosedquantity") val disclosedquantity: Int,
    @SerializedName("squareoff") val squareoff: Double,
    @SerializedName("stoploss") val stoploss: Double,
    @SerializedName("status") val status: String,
    @SerializedName("statusmessage") val statusmessage: String,
    @SerializedName("averageprice") val averageprice: Double,
    @SerializedName("filledquantity") val filledquantity: Int,
    @SerializedName("pendingquantity") val pendingquantity: Int,
    @SerializedName("orderdate") val orderdate: String,
    @SerializedName("ordertime") val ordertime: String,
    @SerializedName("variety") val variety: String
)

data class PositionResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: List<ApiPosition>?
)

data class ApiPosition(
    @SerializedName("tradingsymbol") val tradingsymbol: String,
    @SerializedName("symboltoken") val symboltoken: String,
    @SerializedName("exchange") val exchange: String,
    @SerializedName("producttype") val producttype: String,
    @SerializedName("netqty") val netqty: Int,
    @SerializedName("buyqty") val buyqty: Int,
    @SerializedName("sellqty") val sellqty: Int,
    @SerializedName("buyamount") val buyamount: Double,
    @SerializedName("sellamount") val sellamount: Double,
    @SerializedName("ltp") val ltp: Double,
    @SerializedName("pnl") val pnl: Double,
    @SerializedName("unrealisedpnl") val unrealisedpnl: Double,
    @SerializedName("realisedpnl") val realisedpnl: Double
)

data class LTPResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: LTPData?
)

data class LTPData(
    @SerializedName("ltp") val ltp: Double,
    @SerializedName("open") val open: Double,
    @SerializedName("high") val high: Double,
    @SerializedName("low") val low: Double,
    @SerializedName("close") val close: Double,
    @SerializedName("volume") val volume: Long
)

data class OptionChainResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: OptionChainData?
)

data class OptionChainData(
    @SerializedName("expiry") val expiry: String,
    @SerializedName("strikePrice") val strikePrice: Double,
    @SerializedName("oc") val oc: List<OptionChainItem>?
)

data class OptionChainItem(
    @SerializedName("strikePrice") val strikePrice: Double,
    @SerializedName("callOption") val callOption: OptionDetail?,
    @SerializedName("putOption") val putOption: OptionDetail?
)

data class OptionDetail(
    @SerializedName("symbol") val symbol: String,
    @SerializedName("token") val token: String,
    @SerializedName("ltp") val ltp: Double,
    @SerializedName("oi") val oi: Long,
    @SerializedName("volume") val volume: Long,
    @SerializedName("iv") val iv: Double
)

data class CandleDataResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: List<List<Any>>?
)

data class ProfileResponse(
    @SerializedName("status") val status: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("errorcode") val errorcode: String?,
    @SerializedName("data") val data: ProfileData?
)

data class ProfileData(
    @SerializedName("clientcode") val clientcode: String,
    @SerializedName("name") val name: String,
    @SerializedName("email") val email: String,
    @SerializedName("mobile") val mobile: String
)