package com.jm.simpleorgchart.history.api;
import java.util.UUID;
/** Immutable historical display identity, never a link to a required live record. */
public record HistoryReferenceResponse(String type,UUID id,String displayName) {}
