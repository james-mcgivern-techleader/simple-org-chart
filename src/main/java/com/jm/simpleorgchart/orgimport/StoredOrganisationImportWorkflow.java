package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ImportWorkflowState;

public sealed interface StoredOrganisationImportWorkflow extends ImportWorkflowState
		permits StoredOrganisationImportDraft, StoredOrganisationImportPreview {
}
