package com.jm.simpleorgchart.history;

import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.auth.OidcIdentity;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

/** Called at command boundaries after authorization; domain services never inspect a security context. */
@Component
public class OrganisationChangeContextFactory {

	private final UserRepository users;

	public OrganisationChangeContextFactory(UserRepository users) { this.users = users; }

	public OrganisationChangeContext administrator(LocalOidcUser principal, UUID commandId) {
		return context(principal.localUserId(), OrganisationChangeSource.ADMINISTRATOR_EDIT, commandId, null, null, null);
	}

	public OrganisationChangeContext selfService(LocalOidcUser principal, UUID commandId) {
		return context(principal.localUserId(), OrganisationChangeSource.SELF_SERVICE_EDIT, commandId, null, null, null);
	}

	public OrganisationChangeContext csvUserImport(UUID actorId, UUID commandId, UUID previewId, UUID receiptId) {
		return context(actorId, OrganisationChangeSource.CSV_USER_IMPORT, commandId, previewId, receiptId, null);
	}

	public OrganisationChangeContext organisationJsonImport(UUID actorId, UUID commandId, UUID previewId, UUID receiptId) {
		return context(actorId, OrganisationChangeSource.ORGANISATION_JSON_IMPORT, commandId, previewId, receiptId, null);
	}

	public OrganisationChangeContext undo(LocalOidcUser principal, UUID commandId, UUID receiptId, UUID targetId) {
		return context(principal.localUserId(), OrganisationChangeSource.UNDO, commandId, null, receiptId, targetId);
	}

	public OrganisationChangeContext redo(LocalOidcUser principal, UUID commandId, UUID receiptId, UUID targetId) {
		return context(principal.localUserId(), OrganisationChangeSource.REDO, commandId, null, receiptId, targetId);
	}

	/** Discard the validated claims immediately; the transaction binds the resolved local user separately. */
	public OrganisationChangeContext authentication(OidcIdentity identity) {
		Objects.requireNonNull(identity, "Validated identity is required");
		if (identity.issuer() == null || identity.issuer().isBlank() || identity.subject() == null || identity.subject().isBlank()
				|| !Boolean.TRUE.equals(identity.emailVerified())) throw new IllegalArgumentException("Validated identity is required");
		EmailAddress.of(identity.email());
		return new OrganisationChangeContext(null, OrganisationChangeSource.AUTHENTICATION, null, null, null, null);
	}

	public OrganisationChangeActor actor(User user) {
		Objects.requireNonNull(user, "Resolved local user is required");
		return new OrganisationChangeActor(user.getId(), user.getFullName());
	}

	private OrganisationChangeContext context(UUID actorId, OrganisationChangeSource source, UUID commandId,
			UUID previewId, UUID receiptId, UUID targetId) {
		User user = users.findById(Objects.requireNonNull(actorId))
				.orElseThrow(() -> new IllegalArgumentException("Local actor no longer exists"));
		return new OrganisationChangeContext(actor(user), source, commandId, previewId, receiptId, targetId);
	}
}
