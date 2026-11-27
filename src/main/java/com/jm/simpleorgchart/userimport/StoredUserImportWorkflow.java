package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportWorkflowState;

public sealed interface StoredUserImportWorkflow extends ImportWorkflowState
		permits StoredUserImportDraft, StoredUserImportPreview {
}
