package com.jm.simpleorgchart.history;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record StoredOrganisationChangeSet(UUID id, long revision, Instant committedAt, UUID actorId, String actorDisplayName,
		OrganisationChangeKind kind, OrganisationChangeSource source, UUID commandId, UUID importPreviewId,
		UUID receiptId, UUID parentChangeSetId, UUID undoesChangeSetId, UUID redoesChangeSetId,
		Map<String, String> summaryArguments) {
	public StoredOrganisationChangeSet { summaryArguments = Map.copyOf(summaryArguments); }
}
