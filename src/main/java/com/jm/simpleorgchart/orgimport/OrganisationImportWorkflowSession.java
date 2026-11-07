package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

@Component
@SessionScope
public class OrganisationImportWorkflowSession {
	private StoredOrganisationImportWorkflow current;
	private long version;

	public synchronized Optional<StoredOrganisationImportWorkflow> current(UUID actorId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		return current != null && current.actorId().equals(actorId) ? Optional.of(current) : Optional.empty();
	}

	public synchronized void replace(StoredOrganisationImportWorkflow replacement) {
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		version = Math.incrementExact(version);
		current = replacement;
	}

	// The opaque version detects changes even when another actor's workflow is invisible to this actor.
	public synchronized long version() {
		return version;
	}

	public synchronized boolean replaceIfUnchanged(UUID actorId, long expectedVersion,
			StoredOrganisationImportWorkflow replacement) {
		requireActor(actorId, replacement);
		if (version != expectedVersion) {
			return false;
		}
		replace(replacement);
		return true;
	}

	public synchronized boolean replaceDraftIfCurrent(UUID actorId, UUID expectedId, long expectedVersion,
			StoredOrganisationImportWorkflow replacement) {
		requireActor(actorId, replacement);
		Objects.requireNonNull(expectedId, "Expected draft ID is required");
		if (!(current instanceof StoredOrganisationImportDraft draft) || !draft.actorId().equals(actorId)
				|| !draft.id().equals(expectedId) || draft.version() != expectedVersion) return false;
		replace(replacement);
		return true;
	}

	public synchronized boolean replacePreviewIfCurrent(UUID actorId, StoredOrganisationImportPreview expected,
			StoredOrganisationImportWorkflow replacement) {
		requireActor(actorId, replacement);
		if (current != expected || !expected.actorId().equals(actorId)) return false;
		replace(replacement);
		return true;
	}

	/** Holds the workflow stable until the atomic database confirmation has returned. */
	public synchronized <T> Optional<T> withCurrentPreview(UUID actorId, UUID previewId,
			java.util.function.Function<StoredOrganisationImportPreview, T> action) {
		if (!(current instanceof StoredOrganisationImportPreview preview) || !preview.actorId().equals(actorId)
				|| !preview.id().equals(previewId)) return Optional.empty();
		return Optional.of(action.apply(preview));
	}

	private static void requireActor(UUID actorId, StoredOrganisationImportWorkflow replacement) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(replacement, "Replacement workflow is required");
		if (!actorId.equals(replacement.actorId())) {
			throw new IllegalArgumentException("Replacement workflow must belong to the current actor");
		}
	}
}
