package com.stockanalyzer.client;

import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.Timeframe;

public interface MarketDataClient {

    MarketDataSnapshot fetchDailyHistory(String symbol);

    MarketDataSnapshot fetchIntradayHistory(String symbol, Timeframe interval);
}
