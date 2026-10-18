package com.jm.simpleorgchart.auth;

import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@Service
public class AuthenticatedUserService {

	private final UserRepository userRepository;
	private final UserIdentityRepository identityRepository;
	private final BootstrapAdminPolicy bootstrapAdminPolicy;

	public AuthenticatedUserService(
			UserRepository userRepository,
			UserIdentityRepository identityRepository,
			BootstrapAdminPolicy bootstrapAdminPolicy) {
		this.userRepository = userRepository;
		this.identityRepository = identityRepository;
		this.bootstrapAdminPolicy = bootstrapAdminPolicy;
	}

	@Transactional
	public User provision(OidcIdentity oidcIdentity) {
		IdentityClaims claims = validateIdentity(oidcIdentity);
		Optional<UserIdentity> linkedIdentity = identityRepository.findByIssuerAndSubject(claims.issuer(), claims.subject());
		if (linkedIdentity.isPresent()) {
			return synchronizeEmail(linkedIdentity.get().getUser(), claims.email());
		}

		Optional<User> existingUser = userRepository.findByEmail(claims.email());
		User user;
		if (existingUser.isPresent()) {
			user = existingUser.get();
			if (identityRepository.existsByUserId(user.getId())) {
				throw new IdentityLinkConflictException("the email is already linked to another OIDC identity");
			}
			applyBootstrapRoles(user, claims.email());
		}
		else {
			user = userRepository.save(User.create(
					fullName(oidcIdentity), claims.email(), null, null, null, initialRoles(claims.email())));
		}

		identityRepository.save(UserIdentity.link(user, claims.issuer(), claims.subject()));
		return user;
	}

	private User synchronizeEmail(User user, EmailAddress email) {
		if (userRepository.existsByEmailAndIdNot(email, user.getId())) {
			throw new IdentityLinkConflictException("the synchronized email belongs to another local user");
		}
		// A targeted update cannot flush a stale profile over a concurrent application edit.
		// Clearing the persistence context also makes the returned user reflect committed local edits.
		if (userRepository.synchronizeEmail(user.getId(), email) != 1) {
			throw new IdentityLinkConflictException("the linked local user no longer exists");
		}
		return userRepository.findById(user.getId())
				.orElseThrow(() -> new IdentityLinkConflictException("the linked local user no longer exists"));
	}

	private Set<UserRole> initialRoles(EmailAddress email) {
		return bootstrapAdminPolicy.isBootstrapAdmin(email)
				? Set.of(UserRole.USER, UserRole.ADMIN)
				: Set.of(UserRole.USER);
	}

	private void applyBootstrapRoles(User user, EmailAddress email) {
		if (bootstrapAdminPolicy.isBootstrapAdmin(email) && !user.hasRole(UserRole.ADMIN)) {
			Set<UserRole> roles = new java.util.HashSet<>(user.getRoles());
			roles.add(UserRole.ADMIN);
			user.replaceDetails(
					user.getFullName(), user.getEmail(), user.getManagerId(), user.getTeamId(), user.getJobRole(), roles);
		}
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
