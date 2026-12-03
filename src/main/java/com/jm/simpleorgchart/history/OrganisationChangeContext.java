package com.jm.simpleorgchart.history;

import java.util.Objects;
import java.util.UUID;

/** Immutable command attribution. Only authentication may begin before its local actor exists. */
public record OrganisationChangeContext(OrganisationChangeActor actor, OrganisationChangeSource source,
		UUID commandId, UUID importPreviewId, UUID receiptId, UUID targetChangeSetId, ImportHistorySummary importSummary) {
	public OrganisationChangeContext(OrganisationChangeActor actor, OrganisationChangeSource source, UUID commandId, UUID importPreviewId, UUID receiptId, UUID targetChangeSetId) {
		this(actor,source,commandId,importPreviewId,receiptId,targetChangeSetId,null);
	}
	public OrganisationChangeContext {
		Objects.requireNonNull(source, "Change source is required");
		if (actor == null && source != OrganisationChangeSource.AUTHENTICATION) {
			throw new IllegalArgumentException("A local actor is required");
		}
		boolean control = source == OrganisationChangeSource.UNDO || source == OrganisationChangeSource.REDO;
		if (control != (targetChangeSetId != null)) throw new IllegalArgumentException("Only control changes require a target");
		if(importSummary!=null && source!=OrganisationChangeSource.CSV_USER_IMPORT && source!=OrganisationChangeSource.ORGANISATION_JSON_IMPORT)
			throw new IllegalArgumentException("Import counts require an import source");
	}
	public OrganisationChangeContext withImportSummary(ImportHistorySummary summary) {
		return new OrganisationChangeContext(actor,source,commandId,importPreviewId,receiptId,targetChangeSetId,Objects.requireNonNull(summary));
	}

	public OrganisationChangeContext bindActor(OrganisationChangeActor localActor) {
		if (actor != null || source != OrganisationChangeSource.AUTHENTICATION) {
			throw new IllegalStateException("Authentication actor can only be bound once");
		}
		return new OrganisationChangeContext(Objects.requireNonNull(localActor), source, commandId, importPreviewId, receiptId, targetChangeSetId, importSummary);
	}
}
