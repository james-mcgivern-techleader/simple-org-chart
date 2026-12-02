package com.jm.simpleorgchart.history;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Immutable command metadata; actors and correlation IDs never require a live entity. */
public record OrganisationChangeSetDraft(long revision, Instant committedAt, UUID actorId, String actorDisplayName,
		OrganisationChangeKind kind, OrganisationChangeSource source, UUID commandId, UUID importPreviewId,
		UUID receiptId, UUID parentChangeSetId, UUID undoesChangeSetId, UUID redoesChangeSetId,
		Map<String, String> summaryArguments) {
	public OrganisationChangeSetDraft {
		Objects.requireNonNull(committedAt);
		Objects.requireNonNull(actorId);
		Objects.requireNonNull(actorDisplayName);
		Objects.requireNonNull(kind);
		Objects.requireNonNull(source);
		summaryArguments = Map.copyOf(summaryArguments);
		if (revision < 0 || actorDisplayName.isBlank() || actorDisplayName.length() > 255) {
			throw new IllegalArgumentException("Invalid change revision or actor display name");
		}
		if ((kind == OrganisationChangeKind.BASELINE) != (revision == 0)
				|| (kind == OrganisationChangeKind.BASELINE) != (parentChangeSetId == null)) {
			throw new IllegalArgumentException("Only the revision-zero baseline has no parent");
		}
		boolean validTargets = switch (kind) {
			case BASELINE, ORDINARY -> undoesChangeSetId == null && redoesChangeSetId == null
					&& source != OrganisationChangeSource.UNDO && source != OrganisationChangeSource.REDO;
			case UNDO -> undoesChangeSetId != null && redoesChangeSetId == null && source == OrganisationChangeSource.UNDO;
			case REDO -> redoesChangeSetId != null && undoesChangeSetId == null && source == OrganisationChangeSource.REDO;
		};
		if (!validTargets) throw new IllegalArgumentException("Change kind, source and target do not agree");
	}
}
