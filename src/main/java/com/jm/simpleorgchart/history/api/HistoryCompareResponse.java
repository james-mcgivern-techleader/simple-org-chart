package com.jm.simpleorgchart.history.api;
import com.jm.simpleorgchart.history.compare.*;
public record HistoryCompareResponse(HistoryBoundary from,HistoryBoundary to,HistoricalOrgChartResponse fromChart,
        HistoricalOrgChartResponse toChart,OrganisationHistoryDiff diff) { }
