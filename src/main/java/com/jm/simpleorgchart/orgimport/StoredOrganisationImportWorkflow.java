package com.jm.simpleorgchart.orgimport;

import java.util.UUID;

public sealed interface StoredOrganisationImportWorkflow permits StoredOrganisationImportDraft, StoredOrganisationImportPreview {
	UUID id();
	UUID actorId();
}
