package com.stockanalyzer.strategy;

import com.stockanalyzer.model.IndicatorSignal;
import org.ta4j.core.BarSeries;

public interface IndicatorStrategy {

    String name();

    IndicatorSignal analyze(BarSeries series);
}
