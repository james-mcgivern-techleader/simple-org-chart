package com.jm.simpleorgchart.history;
import java.util.UUID;
public record HistoryControlResult(long revision, UUID changeSetId, UUID targetChangeSetId, OrganisationChangeKind kind) { }
