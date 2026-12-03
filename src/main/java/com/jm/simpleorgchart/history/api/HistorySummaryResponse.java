package com.jm.simpleorgchart.history.api;

import java.time.Instant;
import java.util.*;
import com.jm.simpleorgchart.history.*;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name="HistorySummary")
public record HistorySummaryResponse(UUID id, long revision, Instant committedAt, Actor actor,
        OrganisationChangeKind kind, OrganisationChangeSource source, int proseVersion, String prose,
        int eventCount, List<HistoryReferenceResponse> affectedSubjects, StackStatus stackStatus,
        boolean undoEligible, boolean redoEligible, UUID targetChangeSetId, UUID importPreviewId,
        UUID receiptId, ImportHistorySummary importSummary) {
    public HistorySummaryResponse {affectedSubjects=List.copyOf(affectedSubjects);}
    public record Actor(UUID id,String displayName) {}
    public enum StackStatus {BASELINE,APPLIED,UNDONE,ABANDONED,CONTROL}
}
