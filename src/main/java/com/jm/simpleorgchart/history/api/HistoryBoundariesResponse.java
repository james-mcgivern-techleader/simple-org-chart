package com.jm.simpleorgchart.history.api;
import com.jm.simpleorgchart.history.compare.HistoryBoundary;
public record HistoryBoundariesResponse(HistoryBoundary baseline,HistoryBoundary latest) { }
