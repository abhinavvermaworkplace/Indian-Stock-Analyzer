package com.stockanalyzer.service;

import com.stockanalyzer.dto.ScenarioPlanDto;
import com.stockanalyzer.dto.TradePlanDto;
import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.TechnicalSnapshot;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class ScenarioPlannerService {

    public ScenarioResult buildScenarios(
            MarketDataSnapshot dailyData,
            TechnicalSnapshot dailySnapshot,
            TradePlanDto tradePlan,
            List<String> sizingNotes) {

        List<Candle> candles = dailyData.candles();
        int size = candles.size();
        int lookbackStart = Math.max(0, size - 20);

        double swingLow = Double.MAX_VALUE;
        double swingHigh = Double.MIN_VALUE;
        for (int i = lookbackStart; i < size; i++) {
            Candle c = candles.get(i);
            swingLow = Math.min(swingLow, c.low());
            swingHigh = Math.max(swingHigh, c.high());
        }

        // Classic floor pivot from the previous completed daily bar
        Candle prev = size >= 2 ? candles.get(size - 2) : candles.get(size - 1);
        double pivot = (prev.high() + prev.low() + prev.close()) / 3.0;
        double r1 = (2.0 * pivot) - prev.low();
        double s1 = (2.0 * pivot) - prev.high();

        double price = dailyData.currentPrice();
        double atr = dailySnapshot.atr14() > 0 ? dailySnapshot.atr14() : price * 0.015;

        double support = RiskManagementService.round2(Math.min(swingLow, s1));
        double resistance = RiskManagementService.round2(Math.max(swingHigh, r1));
        double pivotRounded = RiskManagementService.round2(pivot);

        double upsideLow = RiskManagementService.round2(Math.max(price + atr, Math.min(resistance, tradePlan.target1())));
        double upsideHigh = RiskManagementService.round2(Math.max(resistance, tradePlan.target2()));
        double downsideLow = RiskManagementService.round2(Math.max(0.01, Math.min(support, tradePlan.stopLoss() - (0.5 * atr))));
        double downsideHigh = RiskManagementService.round2(Math.max(0.01, Math.max(support, tradePlan.stopLoss())));

        String currencyPrefix = "INR".equalsIgnoreCase(dailyData.currency()) ? "INR " : dailyData.currency() + " ";
        String upsideZone = String.format(Locale.US, "%s%.2f - %.2f (next resistance near %.2f)",
                currencyPrefix, upsideLow, upsideHigh, resistance);
        String downsideZone = String.format(Locale.US, "%s%.2f - %.2f (20-day support near %.2f)",
                currencyPrefix, downsideLow, downsideHigh, support);

        List<String> riskFactors = new ArrayList<>();
        for (IndicatorSignal signal : dailySnapshot.signals()) {
            riskFactors.addAll(signal.warnings());
        }
        riskFactors.addAll(sizingNotes);

        if (riskFactors.isEmpty()) {
            riskFactors.add("No major technical red flags detected; respect the ATR stop-loss and avoid earnings-day gaps.");
        }

        String summaryNote = String.join(" | ", riskFactors)
                + String.format(Locale.US,
                " | Setup invalidates on a daily close below %s%.2f.", currencyPrefix, tradePlan.stopLoss());

        ScenarioPlanDto scenarioPlan = new ScenarioPlanDto(
                upsideZone,
                downsideZone,
                support,
                resistance,
                pivotRounded,
                tradePlan.stopLoss(),
                riskFactors
        );

        return new ScenarioResult(scenarioPlan, summaryNote);
    }

    public record ScenarioResult(ScenarioPlanDto scenarioPlan, String riskNotes) {}
}
