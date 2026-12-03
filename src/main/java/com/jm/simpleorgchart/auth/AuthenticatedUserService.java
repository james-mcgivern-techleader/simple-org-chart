package com.jm.simpleorgchart.auth;

import java.util.Optional;
import java.util.Map;
import jakarta.persistence.EntityManager;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;
import com.jm.simpleorgchart.history.OrganisationHistoryStateReader;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@Service
public class AuthenticatedUserService {

	private final DirectorySearchRefreshService searchRefresh;

	private final UserRepository userRepository;
	private final UserIdentityRepository identityRepository;
	private final ApplicationSetupService applicationSetupService;
	private final OrganisationWriteGuard organisationWriteGuard;
	private final OrganisationChangeContextFactory contexts;
	private final OrganisationHistoryStateReader historyState;
	private final EntityManager entityManager;

	public AuthenticatedUserService(
			UserRepository userRepository,
			UserIdentityRepository identityRepository,
			ApplicationSetupService applicationSetupService,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh,
			OrganisationChangeContextFactory contexts,
			OrganisationHistoryStateReader historyState,
			EntityManager entityManager) {
		this.contexts = contexts;
		this.historyState = historyState;
		this.entityManager = entityManager;
		this.searchRefresh = searchRefresh;
		this.userRepository = userRepository;
		this.identityRepository = identityRepository;
		this.applicationSetupService = applicationSetupService;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public User provision(OidcIdentity oidcIdentity) {
		IdentityClaims claims = validateIdentity(oidcIdentity);
		OrganisationWrite write = organisationWriteGuard.lock();
		boolean recordHistory = applicationSetupService.isComplete();
		if (recordHistory) write = organisationWriteGuard.lock(contexts.authentication(oidcIdentity));
		Optional<UserIdentity> linkedIdentity = identityRepository.findByIssuerAndSubject(claims.issuer(), claims.subject());
		if (linkedIdentity.isPresent()) {
			// Match user edits/deletions: lock setup before the targeted update locks the user row.
			User user = linkedIdentity.get().getUser();
			if (recordHistory) entityManager.refresh(user);
			user = applicationSetupService.claimFirstLogin(user);
			if (recordHistory) write.bindActor(contexts.actor(user));
			return synchronizeEmail(write, user, claims.email(), recordHistory);
		}

		Optional<User> existingUser = userRepository.findByEmail(claims.email());
		User user;
		if (existingUser.isPresent()) {
			user = existingUser.get();
			if (identityRepository.existsByUserId(user.getId())) {
				throw new IdentityLinkConflictException("the email is already linked to another OIDC identity");
			}
		}
		else {
			user = userRepository.save(User.provision(
					fullName(oidcIdentity), claims.email(), java.util.Set.of(UserRole.USER)));
		}

		user = applicationSetupService.claimFirstLogin(user);
		if (recordHistory) {
			write.bindActor(contexts.actor(user));
			if (existingUser.isEmpty()) {
				userRepository.flush();
				write.record(new PersonHistoryEvent.Created(historyState.readPerson(user), Map.of()));
			}
		}
		identityRepository.save(UserIdentity.link(user, claims.issuer(), claims.subject()));
		searchRefresh.refreshPerson(user.getId());
		return user;
	}

	private User synchronizeEmail(OrganisationWrite write, User user, EmailAddress email, boolean recordHistory) {
		if (email.equals(user.getEmail())) {
			return user;
		}
		if (userRepository.existsByEmailAndIdNot(email, user.getId())) {
			throw new IdentityLinkConflictException("the synchronized email belongs to another local user");
		}
		// A targeted update cannot flush a stale profile over a concurrent application edit.
		// Clearing the persistence context also makes the returned user reflect committed local edits.
		var previous = recordHistory ? historyState.readPerson(user) : null;
		if (userRepository.synchronizeEmail(user.getId(), email) != 1) {
			throw new IdentityLinkConflictException("the linked local user no longer exists");
		}
		searchRefresh.refreshPerson(user.getId());
		User synchronizedUser = userRepository.findById(user.getId())
				.orElseThrow(() -> new IdentityLinkConflictException("the linked local user no longer exists"));
		if (recordHistory) write.record(new PersonHistoryEvent.DetailsChanged(previous, historyState.readPerson(synchronizedUser), Map.of()));
		return synchronizedUser;
	}

	private static IdentityClaims validateIdentity(OidcIdentity identity) {
		if (identity == null) {
			throw new InvalidOidcIdentityException("identity is required");
		}
		String issuer = requireText(identity.issuer(), "issuer");
		String subject = requireText(identity.subject(), "subject");
		if (!Boolean.TRUE.equals(identity.emailVerified())) {
			throw new InvalidOidcIdentityException("verified email is required");
		}
		EmailAddress email;
		try {
			email = EmailAddress.of(identity.email());
		}
		catch (IllegalArgumentException exception) {
			throw new InvalidOidcIdentityException("email is invalid");
		}
		return new IdentityClaims(issuer, subject, email);
	}

	private static String requireText(String value, String field) {
		if (value == null || value.isBlank()) {
			throw new InvalidOidcIdentityException(field + " is required");
		}
		return value;
	}

	private static String fullName(OidcIdentity identity) {
		if (identity.name() != null && !identity.name().isBlank()) {
			return identity.name().trim();
		}
		String givenName = trimmed(identity.givenName());
		String familyName = trimmed(identity.familyName());
		String fullName = String.join(" ", givenName, familyName).trim();
		if (fullName.isEmpty()) {
			throw new InvalidOidcIdentityException("usable name is required");
		}
		return fullName;
	}

	private static String trimmed(String value) {
		return value == null ? "" : value.trim();
	}

	private record IdentityClaims(String issuer, String subject, EmailAddress email) {
	}
}
