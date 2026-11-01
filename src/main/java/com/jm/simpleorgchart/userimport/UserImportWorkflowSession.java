package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

@Component
@SessionScope
public class UserImportWorkflowSession {

	private StoredUserImportWorkflow current;

	public synchronized Optional<StoredUserImportWorkflow> current(UUID actorId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		return current != null && current.actorId().equals(actorId)
				? Optional.of(current)
				: Optional.empty();
	}

	public synchronized void replace(StoredUserImportWorkflow replacement) {
		current = Objects.requireNonNull(replacement, "Replacement workflow is required");
	}

	public synchronized boolean replaceIfCurrent(
			UUID actorId,
			UUID expectedId,
			StoredUserImportWorkflow replacement) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected workflow ID is required");
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		if (current == null || !current.actorId().equals(actorId) || !current.id().equals(expectedId)) {
			return false;
		}
		if (!replacement.actorId().equals(actorId)) {
			throw new IllegalArgumentException("Replacement workflow must belong to the current actor");
		}
		current = replacement;
		return true;
	}

	public synchronized boolean replaceDraftIfCurrent(
			UUID actorId,
			UUID expectedId,
			long expectedVersion,
			StoredUserImportWorkflow replacement) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected draft ID is required");
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		if (!(current instanceof StoredUserImportDraft draft)
				|| !draft.actorId().equals(actorId)
				|| !draft.id().equals(expectedId)
				|| draft.version() != expectedVersion) {
			return false;
		}
		if (!replacement.actorId().equals(actorId)) {
			throw new IllegalArgumentException("Replacement workflow must belong to the current actor");
		}
		current = replacement;
		return true;
	}

	public synchronized boolean replacePreviewIfCurrent(
			UUID actorId,
			StoredUserImportPreview expected,
			StoredUserImportWorkflow replacement) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expected, "Expected preview is required");
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		if (current != expected || !expected.actorId().equals(actorId)) {
			return false;
		}
		if (!replacement.actorId().equals(actorId)) {
			throw new IllegalArgumentException("Replacement workflow must belong to the current actor");
		}
		current = replacement;
		return true;
	}

	public synchronized <T> Optional<T> withCurrentPreview(
			UUID actorId,
			UUID expectedId,
			Function<StoredUserImportPreview, T> operation) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected preview ID is required");
		Objects.requireNonNull(operation, "Preview operation is required");
		if (!(current instanceof StoredUserImportPreview preview)
				|| !preview.id().equals(expectedId)
				|| !preview.actorId().equals(actorId)) {
			return Optional.empty();
		}
		return Optional.of(Objects.requireNonNull(operation.apply(preview), "Preview operation result is required"));
	}

	public synchronized boolean confirmIfCurrent(UUID actorId, UUID expectedId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected preview ID is required");
		if (!(current instanceof StoredUserImportPreview preview)
				|| !current.actorId().equals(actorId)
				|| !current.id().equals(expectedId)
				|| preview.confirmed()) {
			return false;
		}
		current = preview.withConfirmed();
		return true;
	}
}
