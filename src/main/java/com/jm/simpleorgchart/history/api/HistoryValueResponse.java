package com.jm.simpleorgchart.history.api;
import java.util.List;
/** Empty values/references mean absent. Lists preserve semantic display order. */
public record HistoryValueResponse(List<String> values,List<HistoryReferenceResponse> references) {
    public HistoryValueResponse {values=List.copyOf(values);references=List.copyOf(references);}
}
