package com.jm.simpleorgchart.history;

import java.util.Objects;
import java.util.UUID;

public record HistoryControlCommand(long expectedRevision, UUID targetChangeSetId,
        OrganisationChangeContext context, UUID rangeReceiptItemId) {
    public HistoryControlCommand {
        Objects.requireNonNull(targetChangeSetId);Objects.requireNonNull(context);
        if(expectedRevision<0||!targetChangeSetId.equals(context.targetChangeSetId())
                ||context.source()!=OrganisationChangeSource.UNDO&&context.source()!=OrganisationChangeSource.REDO)
            throw new IllegalArgumentException("Invalid history control command");
    }
}
