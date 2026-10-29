package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

@Component
@SessionScope
public class UserImportPreviewSession {

	private StoredUserImportPreview current;

	public synchronized Optional<StoredUserImportPreview> current(UUID actorId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		return current != null && current.actorId().equals(actorId)
				? Optional.of(current)
				: Optional.empty();
	}

	public synchronized void replace(StoredUserImportPreview replacement) {
		current = Objects.requireNonNull(replacement, "Replacement preview is required");
	}

	public synchronized boolean replaceIfCurrent(
			UUID actorId,
			UUID expectedId,
			StoredUserImportPreview replacement) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected preview ID is required");
		Objects.requireNonNull(replacement, "Replacement preview is required");
		if (current == null || !current.actorId().equals(actorId) || !current.id().equals(expectedId)) {
			return false;
		}
		if (!replacement.actorId().equals(actorId)) {
			throw new IllegalArgumentException("Replacement preview must belong to the current actor");
		}
		current = replacement;
		return true;
	}

	public synchronized boolean confirmIfCurrent(UUID actorId, UUID expectedId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(expectedId, "Expected preview ID is required");
		if (current == null
				|| !current.actorId().equals(actorId)
				|| !current.id().equals(expectedId)
				|| current.confirmed()) {
			return false;
		}
		current = current.withConfirmed();
		return true;
	}
}
