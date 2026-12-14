# NGas SMC Trader - NSE + MCX Live Trading App

A complete Android trading application with **Smart Money Concepts (SMC)** indicators, **live Hinglish commentary**, and **real-time NSE/MCX data**.

## 🎯 Features

### 📊 Multi-Exchange Support
- **NSE**: NIFTY 50, BANK NIFTY, FINNIFTY, MIDCP NIFTY (Indices + Options)
- **MCX**: NATGASMINI, CRUDEOIL, GOLD, SILVER (Commodity Options via Angel One)

### 🧠 Smart Money Concepts (SMC) Engine
- **FVG** (Fair Value Gap) - Detection & Visualization
- **IFVG** (Inverse FVG) - Filled FVG flip detection
- **CHoCH** (Change of Character) - Trend reversal signals
- **CISD** (Change in State of Delivery) - Strong reversal candles
- **OB** (Order Blocks) - Institutional buying/selling zones with strength tracking

### 💬 Live Hinglish Commentary
Real-time commentary on every candle:
- Candle analysis (hammer, shooting star, doji, marubozu, etc.)
- New FVG/IFVG formation alerts
- CHoCH/CISD detection with entry guidance
- Order Block formation, testing, and mitigation
- Price action at key levels

### 🎯 Live Predictions
- Dynamic entry zones with SL/TP
- Risk:Reward calculation
- Time estimates to target
- Confidence scoring based on SMC confluence

### 🔔 Audio Alerts
- Distinct sounds for OB, CHoCH, CISD, FVG
- Vibration + Push notifications
- Trade entry/exit alerts

### 🛡️ Risk Management
- Auto-suspension on 3 consecutive losses
- Daily loss limit (₹5000 default)
- Spread monitoring
- Low liquidity hours detection
- Trailing stop-loss automation

### 📱 Paper Trading Mode
- Test strategies without real money
- Virtual order placement with SL/TP
- Full SMC analysis on paper trades

## 🏗️ Architecture

```
┌─────────────────────────────────────┐
│           Jetpack Compose UI        │
│  Chart │ Commentary │ Trading Panel │
└──────────────┬──────────────────────┘
               ▼
┌─────────────────────────────────────┐
│         TradingViewModel            │
│  State Management │ Alerts │ Auto   │
└──────────────┬──────────────────────┘
               ▼
┌─────────────────────────────────────┐
│       UnifiedMarketRepository       │
│  NSEApiClient  │  AngelOneApiClient │
│  SMCEngine     │  CommentaryEngine  │
└──────────────┬──────────────────────┘
               ▼
┌─────────────────────────────────────┐
│         Room Database               │
│  Candles │ Orders │ Positions       │
│  SMC Analysis │ Trade History       │
└─────────────────────────────────────┘
```

## 🚀 Getting Started

### Prerequisites
- Android Studio Arctic Fox+
- JDK 17
- Android SDK 34
- Angel One SmartAPI credentials (for MCX live trading)

### Setup

1. **Clone the project**
```bash
cd ngas-smc-trader
```

2. **Configure credentials**
```bash
cp local.properties.example local.properties
# Edit local.properties with your Angel One credentials
```

3. **Build & Run**
```bash
./gradlew assembleDebug
# Install on device
adb install app/build/outputs/apk/debug/app-debug.apk
```

### Angel One API Setup
1. Get SmartAPI credentials from [Angel One SmartAPI](https://smartapi.angelbroking.com/)
2. Enable TOTP for 2FA
3. Add credentials to `local.properties`:
```properties
ANGEL_API_KEY=your_api_key
ANGEL_CLIENT_ID=your_client_id
ANGEL_PASSWORD=your_password
ANGEL_TOTP_SECRET=your_totp_secret
```

## 📖 Usage Guide

### 1. Select Instrument
Tap the **swap icon** in top bar to choose:
- **NSE Indices**: NIFTY, BANK NIFTY, FINNIFTY, MIDCP NIFTY
- **MCX Commodities**: NATGASMINI, CRUDEOIL, GOLD, SILVER
- **Options**: Auto-loads option chain, select strike

### 2. Watch Live Chart
- **Green/Red zones**: Order Blocks (Fresh = solid, Tested = faded)
- **Dashed rectangles**: Fair Value Gaps (FVG)
- **Hatched zones**: Inverse FVG (IFVG)
- **Dashed lines**: CHoCH levels
- **Arrows**: CISD signals
- **Yellow line**: Current price

### 3. Read Commentary (Right Panel)
Live Hinglish updates like:
> "Bhai dekho! 24500 pe **strong bullish candle** bani. Body 85% - buyers full control mein hain!"
> "⚡ **BULLISH CHoCH!** 24450 pe trend reversal. Ab bullish bias rakho!"

### 4. Check Predictions (Bottom Card)
Shows:
- **Direction**: LONG/SHORT/WAIT
- **Entry Zone**: Price range for limit order
- **Stop Loss**: Calculated from structure/ATR
- **Targets**: 1:2 RR, Next OB, 1:3 RR
- **Confidence**: Based on SMC confluence
- **Time Estimate**: 5-15 min / 15-30 min / etc.

### 5. Trade
- **Paper Mode** (default): Tap BUY/SELL for virtual trades
- **Live Mode**: Switch toggle, uses Angel One for MCX
- **Auto SL/TP**: Placed automatically
- **Trailing SL**: Updates every 5 points move

## 🔧 Configuration

### Risk Settings (in SuspensionManager)
```kotlin
MAX_CONSECUTIVE_LOSSES = 3
MAX_DAILY_LOSS = 5000.0
MAX_SPREAD_POINTS = 10.0
SUSPENSION_DURATION_MINUTES = 30
```

### SMC Parameters (in SMCEngine)
```kotlin
MIN_CANDLES_FOR_ANALYSIS = 50
SWING_LOOKBACK = 5
CISD_BODY_MULTIPLIER = 1.5
FVG_MIN_GAP_POINTS = 5.0
```

## 📁 Project Structure

```
app/src/main/kotlin/com/ngas/smctrader/
├── api/
│   ├── AngelOneApiClient.kt      # Angel One REST + WebSocket
│   ├── AngelOneApiService.kt     # Retrofit interfaces
│   └── NSEApiClient.kt           # NSE REST + Polling
├── database/
│   └── AppDatabase.kt            # Room DB with all entities
├── di/
│   ├── AppModule.kt              # Hilt modules
│   └── ViewModelModule.kt
├── manager/
│   ├── AlertManager.kt           # Audio + Notification alerts
│   └── SuspensionManager.kt      # Auto-pause logic
├── model/
│   └── MarketData.kt             # Data classes
├── repository/
│   ├── TradingRepository.kt      # Legacy (Angel One only)
│   └── UnifiedMarketRepository.kt # NSE + MCX unified
├── smc/
│   ├── SMCEngine.kt              # Core SMC detection
│   ├── SMCModels.kt              # SMC data classes
│   └── CommentaryEngine.kt       # Hinglish commentary
├── ui/
│   ├── chart/
│   │   └── SMCChart.kt           # Custom Canvas chart
│   ├── components/
│   │   ├── CommentaryPanel.kt    # Live commentary feed
│   │   ├── InstrumentSelector.kt # Instrument picker
│   │   ├── LivePredictionCard.kt # Prediction display
│   │   └── TradingPanel.kt       # Trading controls
│   ├── theme/
│   │   └── Theme.kt              # Material3 dark theme
│   └── MainScreen.kt             # Main layout
├── viewmodel/
│   └── TradingViewModel.kt       # Main ViewModel
├── NGasSMCApplication.kt         # Hilt Application
└── MainActivity.kt               # Entry point
```

## ⚠️ Important Notes

### NSE Data Limitations
- NSE doesn't provide public WebSocket
- Uses **polling every 3 seconds** for live data
- Option chain from NSE public API
- No live order placement for NSE (paper only)

### MCX via Angel One
- Full WebSocket support for live ticks
- Real order placement with SL/TP
- Requires valid Angel One credentials
- Commodity options: Check lot sizes (NATGASMINI = 250)

### Paper Trading
- Enabled by default
- Simulates fills at LTP
- Tracks virtual P&L
- Perfect for learning SMC

## 🐛 Troubleshooting

### Build Issues
```bash
# Clean and rebuild
./gradlew clean assembleDebug

# If aapt2 issues on ARM64
# The build.gradle.kts has auto-fix for this
```

### Connection Issues
- **NSE**: Check internet, NSE API may have rate limits
- **Angel One**: Verify credentials, check TOTP sync
- **WebSocket**: Check firewall/proxy

### No Data Showing
- Wait 5-10 seconds for initial load
- Check logcat for API errors
- Try switching instruments

## 📝 License

MIT License - Feel free to use and modify.

## 🤝 Contributing

PRs welcome! Areas for improvement:
- More brokers (Zerodha, Upstox, Dhan)
- Better NSE WebSocket (unofficial)
- Backtesting engine
- More SMC patterns (Liquidity Sweeps, etc.)
- Voice commentary (TTS)

---

**Built with ❤️ for Indian traders learning Smart Money Concepts**

> **"Price is what you pay. Value is what you get." - Warren Buffett**
> **"Smart money leaves footprints. Learn to read them." - SMC Trader**