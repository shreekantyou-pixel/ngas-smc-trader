package com.ngas.smctrader.manager

import android.util.Log
import com.ngas.smctrader.model.Order
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

class SuspensionManager {

    private val TAG = "SuspensionManager"

    // Configuration
    private val MAX_CONSECUTIVE_LOSSES = 3
    private val MAX_DAILY_LOSS = 5000.0 // ₹5000
    private val MAX_SPREAD_POINTS = 10.0
    private val SUSPENSION_DURATION_MINUTES = 30
    private val LOW_LIQUIDITY_START_HOUR = 23
    private val LOW_LIQUIDITY_END_HOUR = 9

    // State
    private val _isTradingSuspended = MutableStateFlow(false)
    val isTradingSuspendedFlow = _isTradingSuspended.asStateFlow()

    private val _suspensionReason = MutableStateFlow("")
    val suspensionReasonFlow = _suspensionReason.asStateFlow()

    private val _suspensionUntil = MutableStateFlow(0L)
    val suspensionUntilFlow = _suspensionUntil.asStateFlow()

    private val _consecutiveLosses = AtomicInteger(0)
    private val _dailyPnL = MutableStateFlow(0.0)
    val dailyPnLFlow = _dailyPnL.asStateFlow()

    private val _currentSpread = MutableStateFlow(0.0)
    val currentSpreadFlow = _currentSpread.asStateFlow()

    private var lastCheckTime = System.currentTimeMillis()
    private var autoSuspendJob: kotlinx.coroutines.Job? = null

    // ============================================================
    // PUBLIC API
    // ============================================================

    fun startMonitoring() {
        autoSuspendJob = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            while (true) {
                checkAutoSuspendConditions()
                kotlinx.coroutines.delay(10000) // Check every 10 seconds
            }
        }
    }

    fun stopMonitoring() {
        autoSuspendJob?.cancel()
        autoSuspendJob = null
    }

    fun onTradeClosed(pnl: Double) {
        _dailyPnL.update { it + pnl }

        if (pnl < 0) {
            _consecutiveLosses.incrementAndGet()
            Log.d(TAG, "Loss recorded. Consecutive losses: ${_consecutiveLosses.get()}")
        } else {
            _consecutiveLosses.set(0)
            Log.d(TAG, "Profit recorded. Consecutive losses reset.")
        }

        checkAutoSuspendConditions()
    }

    fun onOrderPlaced() {
        // Reset consecutive losses on new trade (optional logic)
    }

    fun updateSpread(spread: Double) {
        _currentSpread.value = spread
    }

    fun suspendTrading(reason: String, durationMinutes: Long = SUSPENSION_DURATION_MINUTES) {
        if (_isTradingSuspended.value) return

        _isTradingSuspended.value = true
        _suspensionReason.value = reason
        _suspensionUntil.value = System.currentTimeMillis() + (durationMinutes * 60 * 1000)

        Log.w(TAG, "Trading suspended: $reason for ${durationMinutes} minutes")
    }

    fun resumeTrading() {
        _isTradingSuspended.value = false
        _suspensionReason.value = ""
        _suspensionUntil.value = 0L
        _consecutiveLosses.set(0)

        Log.i(TAG, "Trading resumed")
    }

    fun forceResume() {
        resumeTrading()
    }

    fun getRemainingSuspensionTime(): Long {
        val until = _suspensionUntil.value
        val remaining = until - System.currentTimeMillis()
        return if (remaining > 0) remaining else 0
    }

    fun getRemainingSuspensionMinutes(): Int {
        return (getRemainingSuspensionTime() / 60000).toInt()
    }

    fun isSuspended(): Boolean = _isTradingSuspended.value

    fun getSuspensionReason(): String = _suspensionReason.value

    fun getConsecutiveLosses(): Int = _consecutiveLosses.get()

    fun getDailyPnL(): Double = _dailyPnL.value

    fun resetDailyStats() {
        _dailyPnL.value = 0.0
        _consecutiveLosses.set(0)
        Log.d(TAG, "Daily stats reset")
    }

    // ============================================================
    // AUTO-SUSPEND LOGIC
    // ============================================================

    private fun checkAutoSuspendConditions() {
        if (_isTradingSuspended.value) {
            // Check if suspension period has ended
            if (System.currentTimeMillis() >= _suspensionUntil.value) {
                resumeTrading()
            }
            return
        }

        val reasons = mutableListOf<String>()

        // 1. 3 consecutive losses
        if (_consecutiveLosses.get() >= MAX_CONSECUTIVE_LOSSES) {
            reasons.add("3 consecutive stop-loss hits")
        }

        // 2. Daily loss limit exceeded
        if (_dailyPnL.value <= -MAX_DAILY_LOSS) {
            reasons.add("Daily loss limit exceeded: ₹${String.format("%.2f", _dailyPnL.value)}")
        }

        // 3. Low liquidity hours (MCX night session)
        if (isLowLiquidityHour()) {
            reasons.add("Low liquidity hours (MCX night session)")
        }

        // 4. Spread too high
        if (_currentSpread.value > MAX_SPREAD_POINTS) {
            reasons.add("Spread too high: ${String.format("%.1f", _currentSpread.value)} points")
        }

        // 5. Major news events (placeholder - integrate with news API)
        if (isNewsEventTime()) {
            reasons.add("Major news event scheduled")
        }

        if (reasons.isNotEmpty()) {
            suspendTrading(reasons.joinToString("; "))
        }
    }

    private fun isLowLiquidityHour(): Boolean {
        val hour = java.util.Calendar.getInstance().java.util.Calendar.HOUR_OF_DAY
        return hour >= LOW_LIQUIDITY_START_HOUR || hour < LOW_LIQUIDITY_END_HOUR
    }

    private fun isNewsEventTime(): Boolean {
        // Placeholder for news event detection
        // In production, integrate with economic calendar API
        val calendar = java.util.Calendar.getInstance()
        val dayOfWeek = calendar.get(java.util.Calendar.DAY_OF_WEEK)
        val hour = calendar.get(java.util.Calendar.HOUR_OF_DAY)

        // Example: Fed meetings typically on Wednesdays
        // US CPI typically 2nd Wednesday of month at 18:30 IST
        return false // Disable for now
    }

    // ============================================================
    // MANUAL SUSPENSION CONTROLS
    // ============================================================

    fun suspendForNews(durationMinutes: Long = 60) {
        suspendTrading("Manual suspension for news event", durationMinutes)
    }

    fun suspendForReview(durationMinutes: Long = 30) {
        suspendTrading("Manual suspension for review", durationMinutes)
    }

    fun suspendEndOfDay() {
        suspendTrading("End of trading session", 1440) // 24 hours
    }
}