package com.jm.simpleorgchart.history.api;
import java.util.UUID;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name="HistoryHead")
/** Eligibility describes stack order. Commands must still revalidate authorization and domain safety. */
public record HistoryHeadResponse(long revision,UUID latestChangeSetId,UUID activeChangeSetId,UUID nextRedoChangeSetId,
        int undoDepth,int redoDepth,boolean undoAvailable,boolean redoAvailable,String headToken) {}
