package com.jm.simpleorgchart.userimport;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import com.jm.simpleorgchart.importworkflow.ImportPreviewSession;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowStore;

@Component
@SessionScope
public class UserImportWorkflowSession implements ImportPreviewSession<StoredUserImportPreview> {

	private final ImportWorkflowStore<StoredUserImportWorkflow> store = new ImportWorkflowStore<>();

	public Optional<StoredUserImportWorkflow> current(UUID actorId) {
		return store.current(actorId);
	}

	public void replace(StoredUserImportWorkflow replacement) {
		store.replace(replacement);
	}

	public boolean replaceIfCurrent(UUID actorId, UUID expectedId, StoredUserImportWorkflow replacement) {
		return store.replaceIfCurrent(actorId, expectedId, replacement);
	}

	public boolean replaceDraftIfCurrent(
			UUID actorId,
			UUID expectedId,
			long expectedVersion,
			StoredUserImportWorkflow replacement) {
		return store.replaceDraftIfCurrent(actorId, expectedId, expectedVersion, replacement);
	}

	public boolean replacePreviewIfCurrent(
			UUID actorId,
			StoredUserImportPreview expected,
			StoredUserImportWorkflow replacement) {
		return store.replacePreviewIfCurrent(actorId, expected, replacement);
	}

	@Override
	public boolean replacePreviewIfCurrent(
			UUID actorId,
			StoredUserImportPreview expected,
			StoredUserImportPreview replacement) {
		return store.replacePreviewIfCurrent(actorId, expected, replacement);
	}

	@Override
	public <T> Optional<T> withCurrentPreview(
			UUID actorId,
			UUID expectedId,
			Function<StoredUserImportPreview, T> operation) {
		return store.withCurrentPreview(actorId, expectedId, StoredUserImportPreview.class, operation);
	}
}
