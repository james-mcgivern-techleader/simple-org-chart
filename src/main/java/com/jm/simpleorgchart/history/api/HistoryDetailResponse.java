package com.jm.simpleorgchart.history.api;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name="HistoryDetail")
public record HistoryDetailResponse(HistorySummaryResponse summary,List<Event> events,HistoryHeadResponse head) {
    public HistoryDetailResponse {events=List.copyOf(events);}
    public record Event(int sequence,String eventType,int proseVersion,HistoryReferenceResponse subject,String prose,List<Change> changes) {
        public Event {changes=List.copyOf(changes);}
    }
    public record Change(String field,String label,HistoryValueResponse previous,HistoryValueResponse current) {}
}
