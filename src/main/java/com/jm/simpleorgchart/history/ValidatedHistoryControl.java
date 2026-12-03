package com.jm.simpleorgchart.history;

import java.util.List;
import java.util.UUID;

/** Capability created only by the locked control service, consumed once by its recorder. */
public final class ValidatedHistoryControl {
    final long revision;
    final OrganisationChangeContext context;
    final OrganisationChangeKind kind;
    final UUID changeSetId,parentId,activeId,redoId,rangeItemId;
    final List<OrganisationHistoryEvent> events;
    final OrganisationHistoryRecorder.Recording recording;
    ValidatedHistoryControl(long revision,OrganisationChangeContext context,OrganisationChangeKind kind,UUID changeSetId,
            UUID parentId,UUID activeId,UUID redoId,List<OrganisationHistoryEvent> events,OrganisationHistoryRecorder.Recording recording,UUID rangeItemId){
        this.revision=revision;this.context=context;this.kind=kind;this.changeSetId=changeSetId;this.parentId=parentId;
        this.activeId=activeId;this.redoId=redoId;this.events=List.copyOf(events);this.recording=recording;this.rangeItemId=rangeItemId;
    }
}
