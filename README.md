# Indian Stock Analyzer API (NSE/BSE)

A local, production-grade **Java 17+ / Spring Boot 3.4** REST API microservice for on-demand technical analysis, volatility-adjusted risk management, and confluence-based trade signals on Indian equities (`.NS` / `.BO`) using free Yahoo Finance candlestick data and **ta4j 0.18**.

## Folder Structure

```text
e:\StockAnalyzer
├── pom.xml
├── README.md
└── src
    ├── main
    │   ├── java/com/stockanalyzer
    │   │   ├── StockAnalyzerApplication.java
    │   │   ├── client
    │   │   │   ├── MarketDataClient.java
    │   │   │   ├── YahooFinanceClient.java
    │   │   │   └── dto/YahooChartResponse.java
    │   │   ├── config
    │   │   │   ├── AppProperties.java
    │   │   │   └── HttpClientConfig.java
    │   │   ├── controller
    │   │   │   └── StockAnalysisController.java
    │   │   ├── dto
    │   │   │   ├── AnalysisRequest.java
    │   │   │   ├── AnalysisResponse.java
    │   │   │   ├── ApiErrorResponse.java
    │   │   │   ├── DecisionDto.java
    │   │   │   ├── IndicatorsDto.java
    │   │   │   ├── ScenarioPlanDto.java
    │   │   │   └── TradePlanDto.java
    │   │   ├── exception
    │   │   │   ├── ExternalApiException.java
    │   │   │   ├── GlobalExceptionHandler.java
    │   │   │   ├── InsufficientDataException.java
    │   │   │   ├── InvalidTickerException.java
    │   │   │   └── RateLimitExceededException.java
    │   │   ├── model
    │   │   │   ├── Candle.java
    │   │   │   ├── IndicatorSignal.java
    │   │   │   ├── MarketDataSnapshot.java
    │   │   │   ├── SignalDirection.java
    │   │   │   ├── TechnicalSnapshot.java
    │   │   │   ├── Timeframe.java
    │   │   │   └── TradeAction.java
    │   │   ├── service
    │   │   │   ├── DecisionEngine.java
    │   │   │   ├── RiskManagementService.java
    │   │   │   ├── ScenarioPlannerService.java
    │   │   │   ├── StockAnalysisService.java
    │   │   │   └── TechnicalAnalysisEngine.java
    │   │   └── strategy
    │   │       ├── AtrVolatilityStrategy.java
    │   │       ├── IndicatorStrategy.java
    │   │       ├── MacdTrendStrategy.java
    │   │       ├── MovingAverageStrategy.java
    │   │       ├── RsiMomentumStrategy.java
    │   │       └── VolumeConfirmationStrategy.java
    │   └── resources
    │       └── application.yml
    └── test
        └── java/com/stockanalyzer
            ├── client/YahooFinanceClientTest.java
            ├── controller/StockAnalysisControllerTest.java
            └── service
                ├── DecisionEngineTest.java
                ├── RiskManagementServiceTest.java
                └── TechnicalAnalysisEngineTest.java
```

## Run Locally

> Ensure `JAVA_HOME` points to JDK 17 or JDK 21 (the system default `java` may be JDK 8).

```powershell
$env:JAVA_HOME = "C:\Users\abhin\Downloads\jdk-21_windows-x64_bin\jdk-21.0.9"
mvn spring-boot:run
```

Or run the packaged JAR:

```powershell
mvn clean package
java -jar target/indian-stock-analyzer-1.0.0.jar
```

The service listens on `http://localhost:8080`.

## Endpoints

### `GET /api/v1/health`
Simple readiness check.

### `POST /api/v1/intraday/top-picks` *(Separate MIS Intraday Screener)*

Scans 25 high-liquidity NIFTY 50 stocks on `5m`/`15m` candles (best run between `09:30–14:30 IST`) and returns only the top 1-5 clean ORB breakout/breakdown `BUY_LONG` or `SELL_SHORT` setups that fit your capital, risk, and brokerage/charge sanity check (`estimatedCharges <= 40%` of Target 1 profit). Fetches `recentNews` only for the final winners.

```json
{
  "capital": 20000,
  "riskAmount": 200,
  "interval": "15m",
  "limit": 2
}
```

### `POST /api/v1/intraday/analyze` *(Separate MIS Intraday Flow)*

Completely isolated from Swing/Delivery (`com.stockanalyzer.intraday`). Uses **5m/15m candles only**: Session VWAP, 15-minute Opening Range Breakout (09:15-09:30 IST), intraday EMA (9/21), RSI (14), intraday ATR (14) (`1:1.5` / `1:2.5` R:R), intraday volume ratio, `NIFTY 50` intraday bias, session-timing guards (`OPENING_VOLATILITY` / `PRIME_SESSION` / `LATE_SESSION`), estimated MIS round-trip charges, and latest 3 news headlines. Supports both `BUY_LONG` and `SELL_SHORT`.

```json
{
  "symbol": "SBIN.NS",
  "capital": 20000,
  "riskAmount": 200,
  "interval": "15m"
}
```

### `POST /api/v1/swing/top-picks` *(CNC Delivery Swing Screener)*

Scans a curated watchlist of 25 liquid NIFTY 50 blue-chip stocks on daily candles (3-15 day CNC swing horizon) and returns only the top 1-5 qualified `BUY` / `STRONG_BUY` setups ranked by confluence score, ADX trend strength, and 1-year backtest win rate, along with the latest 3 Google News RSS headlines (`recentNews`). Returns an empty `picks` array if no stocks qualify today.

```json
{
  "capital": 20000,
  "riskAmount": 500,
  "limit": 2
}
```

*(Optional: pass `"symbols": ["SBIN.NS", "INFY.NS", "HDFCBANK.NS"]` to scan a custom watchlist.)*

### `POST /api/v1/analyze`

By default returns a **compact** response with NSE/BSE `marketStatus` (`OPEN` / `CLOSED`). Pass `?detail=full` for the complete indicator and scenario breakdown.

**Request Body** (pass **either** `riskAmount` in ₹ or `riskPercentage` in %; `interval` is optional `"5m"` or `"15m"`, defaults to `"15m"`):

```json
{
  "symbol": "RELIANCE.NS",
  "capital": 10000,
  "riskAmount": 200,
  "interval": "15m"
}
```

*(Backward-compatible: you can still pass `"riskPercentage": 2.0` instead of `"riskAmount"`.)*

**Sample `curl` (PowerShell / Bash):**

```bash
curl -X POST http://localhost:8080/api/v1/analyze \
  -H "Content-Type: application/json" \
  -d '{"symbol":"RELIANCE.NS","capital":10000,"riskAmount":200,"interval":"15m"}'
```

**Sample PowerShell:**

```powershell
Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/analyze" `
  -ContentType "application/json" `
  -Body '{"symbol":"RELIANCE.NS","capital":10000,"riskAmount":200,"interval":"15m"}' | ConvertTo-Json -Depth 6
```

## Indicator Engine & Weights

| Strategy | Weight | Computation |
|---|---|---|
| `MovingAverageStrategy` | 30% | EMA (9, 21) crossover, SMA (20, 50, 200) alignment & golden/death cross |
| `MacdTrendStrategy` | 25% | MACD (12, 26, 9) line vs signal line crossover & histogram slope |
| `RsiMomentumStrategy` | 20% | RSI (14) with overbought (>70), oversold (<30), and extreme (>78) guards |
| `VolumeConfirmationStrategy` | 15% | Current volume vs prior 20-period average with spike direction check |
| `AtrVolatilityStrategy` | 10% | ATR (14) and ATR% volatility regime classification |

An intraday confirmation (`5m` or `15m`) adjusts the confluence score by up to `±6` points.

## Deploy Free on Render (via GitHub)

1. Push `e:\StockAnalyzer` to a **GitHub** repo (`.gitignore` already excludes `target/`).
2. Go to [render.com](https://render.com) → **New +** → **Web Service** → connect your GitHub repo.
3. Render automatically detects `Dockerfile` (`runtime: docker`, `plan: free`, health check `/api/v1/health`, dynamic `$PORT`).
4. *(Recommended)* Under **Environment**, add:
   - `API_KEY` = any strong random secret (if unset, endpoints remain open; when set, send header `X-API-Key: <your-key>` from Postman).
5. Click **Create Web Service**. Once live, hit `https://<your-service>.onrender.com/api/v1/swing/top-picks` or `/api/v1/intraday/top-picks` from Postman anywhere.

> Free Render instances sleep after 15 min idle — the first request takes ~30–50 seconds to wake up.

## Error Handling

| HTTP Status | Code | Trigger |
|---|---|---|
| `400` | `INVALID_TICKER` | Missing `.NS`/`.BO` suffix, unsupported interval, or symbol not found |
| `400` | `VALIDATION_ERROR` | Missing/out-of-range `capital`, `riskPercentage`, or malformed symbol |
| `422` | `INSUFFICIENT_MARKET_DATA` | Fewer than 35 valid candles returned |
| `429` | `RATE_LIMIT_EXCEEDED` | Yahoo Finance HTTP 429 |
| `502` | `MARKET_DATA_PROVIDER_ERROR` | Both primary and fallback Yahoo hosts failed |

> **Disclaimer:** This service is for educational and analytical purposes only and does not constitute SEBI-registered investment advice.
