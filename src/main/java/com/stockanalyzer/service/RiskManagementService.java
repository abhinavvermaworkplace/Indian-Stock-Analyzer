package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.TradePlanDto;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.TradeAction;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class RiskManagementService {

    private final AppProperties properties;

    public RiskManagementService(AppProperties properties) {
        this.properties = properties;
    }

    public RiskCalculationResult calculate(
            double currentPrice,
            double capital,
            double maxRiskBudget,
            TechnicalSnapshot daily,
            TradeAction action) {

        double atrMultiplier = properties.risk().atrStopLossMultiplier();
        double primaryRR = properties.risk().primaryRiskReward();
        double secondaryRR = properties.risk().secondaryRiskReward();

        double effectiveAtr = daily.atr14() > 0 ? daily.atr14() : currentPrice * 0.015;
        double entryPrice = round2(currentPrice);
        double rawStopLoss = entryPrice - (atrMultiplier * effectiveAtr);
        double stopLoss = round2(Math.max(0.01, rawStopLoss));
        double riskPerShare = entryPrice - stopLoss;
        if (riskPerShare <= 0.0) {
            riskPerShare = round2(Math.max(0.01, entryPrice * 0.015));
            stopLoss = round2(Math.max(0.01, entryPrice - riskPerShare));
        }

        double target1 = round2(entryPrice + (riskPerShare * primaryRR));
        double target2 = round2(entryPrice + (riskPerShare * secondaryRR));
        double maxRiskAmount = round2(maxRiskBudget);
        double effectiveRiskPct = capital > 0 ? round2((maxRiskAmount / capital) * 100.0) : 0.0;

        int riskBasedQty = (int) Math.floor(maxRiskAmount / riskPerShare);
        int capitalCappedQty = (int) Math.floor(capital / entryPrice);
        int eligibleQty = Math.max(0, Math.min(riskBasedQty, capitalCappedQty));

        boolean isBuyAction = action == TradeAction.BUY || action == TradeAction.STRONG_BUY;
        int recommendedQty = isBuyAction ? eligibleQty : 0;

        List<String> sizingNotes = new ArrayList<>();
        if (!isBuyAction) {
            sizingNotes.add(String.format(Locale.US,
                    "Position quantity set to 0 because action is %s (hypothetical levels shown for reference)", action));
        } else if (capitalCappedQty == 0) {
            sizingNotes.add(String.format(Locale.US,
                    "Capital (%.2f) is below single-share price (%.2f); cannot purchase even 1 share",
                    capital, entryPrice));
        } else if (riskBasedQty == 0) {
            sizingNotes.add(String.format(Locale.US,
                    "Max risk budget (%.2f, %.2f%% of capital) is smaller than 1.5x ATR stop distance (%.2f/share)",
                    maxRiskAmount, effectiveRiskPct, riskPerShare));
        } else if (capitalCappedQty < riskBasedQty) {
            sizingNotes.add(String.format(Locale.US,
                    "Quantity capped by available capital (%d shares max vs %d allowed by risk budget)",
                    capitalCappedQty, riskBasedQty));
        }

        double capitalRequired = round2(recommendedQty * entryPrice);
        double estimatedLossAtStop = round2(recommendedQty * riskPerShare);

        String rrLabel = "1:" + formatRatio(primaryRR);
        TradePlanDto tradePlan = new TradePlanDto(
                entryPrice,
                stopLoss,
                target1,
                target2,
                rrLabel,
                recommendedQty,
                maxRiskAmount,
                capitalRequired,
                estimatedLossAtStop
        );

        return new RiskCalculationResult(tradePlan, sizingNotes);
    }

    private String formatRatio(double ratio) {
        if (Math.abs(ratio - Math.rint(ratio)) < 1e-6) {
            return String.valueOf((long) Math.rint(ratio));
        }
        return String.format(Locale.US, "%.1f", ratio);
    }

    public static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public record RiskCalculationResult(TradePlanDto tradePlan, List<String> sizingNotes) {}
}
