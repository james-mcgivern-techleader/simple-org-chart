package com.jm.simpleorgchart.orgimport;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import com.jm.simpleorgchart.importworkflow.ImportPreviewSession;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowStore;

@Component
@SessionScope
public class OrganisationImportWorkflowSession implements ImportPreviewSession<StoredOrganisationImportPreview> {

	private final ImportWorkflowStore<StoredOrganisationImportWorkflow> store = new ImportWorkflowStore<>();

	public Optional<StoredOrganisationImportWorkflow> current(UUID actorId) {
		return store.current(actorId);
	}

	public void replace(StoredOrganisationImportWorkflow replacement) {
		store.replace(replacement);
	}

	public long version() {
		return store.version();
	}

	public boolean replaceIfUnchanged(
			UUID actorId,
			long expectedVersion,
			StoredOrganisationImportWorkflow replacement) {
		return store.replaceIfUnchanged(actorId, expectedVersion, replacement);
	}

	public boolean replaceIfCurrent(
			UUID actorId,
			UUID expectedId,
			StoredOrganisationImportWorkflow replacement) {
		return store.replaceIfCurrent(actorId, expectedId, replacement);
	}

	public boolean replaceDraftIfCurrent(
			UUID actorId,
			UUID expectedId,
			long expectedVersion,
			StoredOrganisationImportWorkflow replacement) {
		return store.replaceDraftIfCurrent(actorId, expectedId, expectedVersion, replacement);
	}

	public boolean replacePreviewIfCurrent(
			UUID actorId,
			StoredOrganisationImportPreview expected,
			StoredOrganisationImportWorkflow replacement) {
		return store.replacePreviewIfCurrent(actorId, expected, replacement);
	}

	@Override
	public boolean replacePreviewIfCurrent(
			UUID actorId,
			StoredOrganisationImportPreview expected,
			StoredOrganisationImportPreview replacement) {
		return store.replacePreviewIfCurrent(actorId, expected, replacement);
	}

	@Override
	public <T> Optional<T> withCurrentPreview(
			UUID actorId,
			UUID expectedId,
			Function<StoredOrganisationImportPreview, T> operation) {
		return store.withCurrentPreview(actorId, expectedId, StoredOrganisationImportPreview.class, operation);
	}
}
