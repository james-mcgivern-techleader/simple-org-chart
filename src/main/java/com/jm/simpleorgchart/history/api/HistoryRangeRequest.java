package com.jm.simpleorgchart.history.api;

import java.util.List;
import java.util.UUID;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import tools.jackson.databind.annotation.JsonDeserialize;

public record HistoryRangeRequest(
        @NotNull @Min(0) @JsonDeserialize(using=HistoryControlRequest.RevisionDeserializer.class) Long expectedRevision,
        @NotEmpty @Size(max=100) List<@NotNull UUID> targetChangeSetIds) {
    @JsonAnySetter public void rejectUnknown(String field,Object value) { throw new IllegalArgumentException("Unknown history range field"); }
}
