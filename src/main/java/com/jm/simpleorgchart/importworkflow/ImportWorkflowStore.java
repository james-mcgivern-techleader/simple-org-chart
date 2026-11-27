package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

public final class ImportWorkflowStore<W extends ImportWorkflowState> {

	private W current;
	private long version;

	public synchronized Optional<W> current(UUID actorId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		return current != null && current.actorId().equals(actorId)
				? Optional.of(current)
				: Optional.empty();
	}

	public synchronized long version() {
		return version;
	}

	public synchronized void replace(W replacement) {
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		version = Math.incrementExact(version);
		current = replacement;
	}

	public synchronized boolean replaceIfUnchanged(UUID actorId, long expectedVersion, W replacement) {
		requireActor(actorId, replacement);
		if (version != expectedVersion) {
			return false;
		}
		replace(replacement);
		return true;
	}

	public synchronized boolean replaceIfCurrent(UUID actorId, UUID expectedId, W replacement) {
		requireActor(actorId, replacement);
		Objects.requireNonNull(expectedId, "Expected workflow ID is required");
		if (current == null || !current.actorId().equals(actorId) || !current.id().equals(expectedId)) {
			return false;
		}
		replace(replacement);
		return true;
	}

	public synchronized boolean replaceDraftIfCurrent(
			UUID actorId,
			UUID expectedId,
			long expectedVersion,
			W replacement) {
		requireActor(actorId, replacement);
		Objects.requireNonNull(expectedId, "Expected draft ID is required");
		if (!(current instanceof ImportDraftState draft)
				|| !draft.actorId().equals(actorId)
				|| !draft.id().equals(expectedId)
				|| draft.version() != expectedVersion) {
			return false;
		}
		replace(replacement);
		return true;
	}

	public synchronized boolean replacePreviewIfCurrent(
			UUID actorId,
			ImportPreviewState expected,
			W replacement) {
		requireActor(actorId, replacement);
		Objects.requireNonNull(expected, "Expected preview is required");
		if (current != expected || !expected.actorId().equals(actorId)) {
			return false;
		}
		replace(replacement);
		return true;
	}

	public synchronized <P extends ImportPreviewState, T> Optional<T> withCurrentPreview(
			UUID actorId,
			UUID expectedId,
			Class<P> previewType,
			Function<P, T> operation) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected preview ID is required");
		Objects.requireNonNull(previewType, "Preview type is required");
		Objects.requireNonNull(operation, "Preview operation is required");
		if (!previewType.isInstance(current)) {
			return Optional.empty();
		}
		P preview = previewType.cast(current);
		if (!preview.id().equals(expectedId) || !preview.actorId().equals(actorId)) {
			return Optional.empty();
		}
		return Optional.of(Objects.requireNonNull(operation.apply(preview), "Preview operation result is required"));
	}

	private static void requireActor(UUID actorId, ImportWorkflowState replacement) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		if (!replacement.actorId().equals(actorId)) {
			throw new IllegalArgumentException("Replacement workflow must belong to the current actor");
		}
	}
}
