package com.jm.simpleorgchart.userimport;

import java.util.UUID;

public sealed interface StoredUserImportWorkflow permits StoredUserImportDraft, StoredUserImportPreview {

	UUID id();

	UUID actorId();
}
