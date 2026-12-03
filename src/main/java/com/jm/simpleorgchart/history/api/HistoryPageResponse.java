package com.jm.simpleorgchart.history.api;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name="HistoryPage")
public record HistoryPageResponse(List<HistorySummaryResponse> items,Long nextBeforeRevision,HistoryHeadResponse head) {
    public HistoryPageResponse {items=List.copyOf(items);}
}
