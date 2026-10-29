package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@ExtendWith(MockitoExtension.class)
class AuthenticatedUserServiceTests {
	private static final JobRole TEST_ROLE = JobRole.create("Test Role");

	@Mock
	private UserRepository userRepository;

	@Mock
	private UserIdentityRepository identityRepository;

	@Mock
	private ApplicationSetupService applicationSetupService;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	private AuthenticatedUserService service;

	@BeforeEach
	void setUp() {
		lenient().when(organisationWriteGuard.lock()).thenReturn(organisationWrite);
		service = new AuthenticatedUserService(
				userRepository, identityRepository, applicationSetupService, organisationWriteGuard);
	}

	@Test
	void rejectsInvalidIdentityBeforeLockingOrReadingOrganisationState() {
		assertThatThrownBy(() -> service.provision(new OidcIdentity(
				"https://issuer.example.com", "subject", "not-an-email", true,
				"Ada", null, null)))
				.isInstanceOf(InvalidOidcIdentityException.class);

		verifyNoInteractions(organisationWriteGuard, identityRepository, userRepository, applicationSetupService);
	}

	@Test
	void locksAfterClaimValidationAndBeforeIdentityUserAndSetupReads() {
		EmailAddress email = EmailAddress.of("existing@example.com");
		User existing = user("Existing User", "existing@example.com", Set.of(UserRole.USER));
		when(userRepository.findByEmail(email)).thenReturn(Optional.of(existing));
		when(identityRepository.existsByUserId(existing.getId())).thenReturn(false);
		when(applicationSetupService.claimFirstLogin(existing)).thenReturn(existing);

		service.provision(identity("Provider Name", "Provider", "Name", "existing@example.com"));

		InOrder ordered = inOrder(organisationWriteGuard, identityRepository, userRepository, applicationSetupService);
		ordered.verify(organisationWriteGuard).lock();
		ordered.verify(identityRepository).findByIssuerAndSubject("https://issuer.example.com", "subject-123");
		ordered.verify(userRepository).findByEmail(email);
		ordered.verify(applicationSetupService).claimFirstLogin(existing);
	}

	@Test
	void marksNewlyProvisionedUserAsChanged() {
		when(userRepository.findByEmail(EmailAddress.of("ada@example.com"))).thenReturn(Optional.empty());
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(applicationSetupService.claimFirstLogin(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		service.provision(identity("Ada Lovelace", "Ada", "Lovelace", "ada@example.com"));

		verify(organisationWrite).markChanged();
	}

	@Test
	void linkingExistingMatchingUserDoesNotItselfMarkChanged() {
		User existing = user("Existing User", "existing@example.com", Set.of(UserRole.USER));
		when(userRepository.findByEmail(EmailAddress.of("existing@example.com"))).thenReturn(Optional.of(existing));
		when(identityRepository.existsByUserId(existing.getId())).thenReturn(false);
		when(applicationSetupService.claimFirstLogin(existing)).thenReturn(existing);

		service.provision(identity("Provider Name", "Provider", "Name", "existing@example.com"));

		verify(identityRepository).save(any(UserIdentity.class));
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void marksDifferentSynchronizedEmailBeforeTargetedUpdate() {
		User linked = user("Local Name", "before@example.com", Set.of(UserRole.USER));
		when(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "subject-123"))
				.thenReturn(Optional.of(UserIdentity.link(linked, "https://issuer.example.com", "subject-123")));
		when(applicationSetupService.claimFirstLogin(linked)).thenReturn(linked);
		when(userRepository.existsByEmailAndIdNot(EmailAddress.of("after@example.com"), linked.getId())).thenReturn(false);
		stubEmailSynchronization(linked, "after@example.com");

		service.provision(identity("Provider Name", "Provider", "Name", "after@example.com"));

		InOrder ordered = inOrder(organisationWrite, userRepository);
		ordered.verify(organisationWrite).markChanged();
		ordered.verify(userRepository).synchronizeEmail(linked.getId(), EmailAddress.of("after@example.com"));
	}

	@Test
	void unchangedLinkedEmailSkipsSynchronizationAndDoesNotMarkChanged() {
		User linked = user("Local Name", "same@example.com", Set.of(UserRole.USER));
		when(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "subject-123"))
				.thenReturn(Optional.of(UserIdentity.link(linked, "https://issuer.example.com", "subject-123")));
		when(applicationSetupService.claimFirstLogin(linked)).thenReturn(linked);

		User provisioned = service.provision(identity("Provider Name", "Provider", "Name", " SAME@EXAMPLE.COM "));

		assertThat(provisioned).isSameAs(linked);
		verify(userRepository, never()).existsByEmailAndIdNot(any(), any());
		verify(userRepository, never()).synchronizeEmail(any(), any());
		verify(userRepository, never()).findById(any());
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void createsUserWithUserRoleAndIdentityForVerifiedIdentity() {
		when(userRepository.findByEmail(EmailAddress.of("ada@example.com"))).thenReturn(Optional.empty());
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(applicationSetupService.claimFirstLogin(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User provisioned = service.provision(identity("Ada Lovelace", "Ada", "Lovelace", " Ada@Example.COM "));

		assertThat(provisioned.getFullName()).isEqualTo("Ada Lovelace");
		assertThat(provisioned.getEmail()).isEqualTo(EmailAddress.of("ada@example.com"));
		assertThat(provisioned.getManagerId()).isNull();
		assertThat(provisioned.getTeamId()).isNull();
		assertThat(provisioned.getJobRole()).isNull();
		assertThat(provisioned.getOnboardingState()).isEqualTo(UserOnboardingState.PROVISIONED);
		assertThat(provisioned.getRoles()).containsExactly(UserRole.USER);
		ArgumentCaptor<UserIdentity> identity = ArgumentCaptor.forClass(UserIdentity.class);
		verify(identityRepository).save(identity.capture());
		assertThat(identity.getValue().getUser()).isSameAs(provisioned);
		assertThat(identity.getValue().getIssuer()).isEqualTo("https://issuer.example.com");
		assertThat(identity.getValue().getSubject()).isEqualTo("subject-123");
	}

	@Test
	void delegatesFirstLoginClaimForNewUser() {
		EmailAddress email = EmailAddress.of("admin@example.com");
		when(userRepository.findByEmail(email)).thenReturn(Optional.empty());
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(applicationSetupService.claimFirstLogin(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.grantRole(UserRole.ADMIN);
			return user;
		});

		User provisioned = service.provision(identity("Administrator", "Admin", "User", "admin@example.com"));

		assertThat(provisioned.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		verify(applicationSetupService).claimFirstLogin(provisioned);
	}

	@Test
	void prefersUsableNameAndFallsBackToGivenAndFamilyNames() {
		when(userRepository.findByEmail(EmailAddress.of("named@example.com"))).thenReturn(Optional.empty());
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(applicationSetupService.claimFirstLogin(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User named = service.provision(identity("  Preferred Name  ", "Given", "Family", "named@example.com"));

		assertThat(named.getFullName()).isEqualTo("Preferred Name");

		when(userRepository.findByEmail(EmailAddress.of("fallback@example.com"))).thenReturn(Optional.empty());
		User fallback = service.provision(new OidcIdentity(
				"https://second-issuer.example.com", "subject-456", "fallback@example.com", true,
				" ", " Ada ", " Lovelace "));

		assertThat(fallback.getFullName()).isEqualTo("Ada Lovelace");
	}

	@Test
	void linksExistingUserByNormalizedVerifiedEmail() {
		User existing = user("Existing User", "existing@example.com", Set.of(UserRole.USER));
		when(userRepository.findByEmail(EmailAddress.of("existing@example.com"))).thenReturn(Optional.of(existing));
		when(identityRepository.existsByUserId(existing.getId())).thenReturn(false);
		when(applicationSetupService.claimFirstLogin(existing)).thenReturn(existing);

		User provisioned = service.provision(identity("Provider Name", "Provider", "Name", " EXISTING@EXAMPLE.COM "));

		assertThat(provisioned).isSameAs(existing);
		assertThat(provisioned.getFullName()).isEqualTo("Existing User");
		assertThat(provisioned.getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		verify(identityRepository).save(any(UserIdentity.class));
		verify(applicationSetupService).claimFirstLogin(existing);
	}

	@Test
	void loadsLinkedUserByIssuerAndSubjectBeforeMatchingEmailAndChecksSetupClaim() {
		User linked = user("Local Name", "before@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		UserIdentity identity = UserIdentity.link(linked, "https://issuer.example.com", "subject-123");
		when(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "subject-123"))
				.thenReturn(Optional.of(identity));
		when(userRepository.existsByEmailAndIdNot(EmailAddress.of("after@example.com"), linked.getId())).thenReturn(false);
		stubEmailSynchronization(linked, "after@example.com");
		when(applicationSetupService.claimFirstLogin(linked)).thenReturn(linked);

		User provisioned = service.provision(identity("Provider Name", "Provider", "Name", "after@example.com"));

		assertThat(provisioned).isSameAs(linked);
		assertThat(provisioned.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
		assertThat(provisioned.getFullName()).isEqualTo("Local Name");
		assertThat(provisioned.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		verify(applicationSetupService).claimFirstLogin(linked);
		verify(userRepository, never()).findByEmail(any());
	}

	@Test
	void preservesDistinctNonBlankIssuerAndSubjectValuesWhenResolvingAnIdentity() {
		String exactIssuer = "https://issuer.example.com";
		String exactSubject = "alice";
		String paddedIssuer = exactIssuer + " ";
		String paddedSubject = exactSubject + " ";
		User exactIdentityUser = user("Exact Identity", "exact@example.com", Set.of(UserRole.USER));
		when(identityRepository.findByIssuerAndSubject(anyString(), anyString()))
				.thenAnswer(invocation -> exactIssuer.equals(invocation.getArgument(0))
						&& exactSubject.equals(invocation.getArgument(1))
								? Optional.of(UserIdentity.link(exactIdentityUser, exactIssuer, exactSubject))
								: Optional.empty());
		when(userRepository.findByEmail(EmailAddress.of("padded@example.com"))).thenReturn(Optional.empty());
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(applicationSetupService.claimFirstLogin(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User provisioned = service.provision(new OidcIdentity(
				paddedIssuer, paddedSubject, "padded@example.com", true, "Padded Identity", null, null));

		assertThat(provisioned).isNotSameAs(exactIdentityUser);
		verify(identityRepository).findByIssuerAndSubject(paddedIssuer, paddedSubject);
		ArgumentCaptor<UserIdentity> identity = ArgumentCaptor.forClass(UserIdentity.class);
		verify(identityRepository).save(identity.capture());
		assertThat(identity.getValue().getIssuer()).isEqualTo(paddedIssuer);
		assertThat(identity.getValue().getSubject()).isEqualTo(paddedSubject);
	}

	@Test
	void synchronizesOnlyEmailForLaterLogins() {
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		JobRole jobRole = JobRole.create("Director");
		User linked = User.create(
				"Local Name", EmailAddress.of("before@example.com"), managerId, teamId, jobRole,
				Set.of(UserRole.USER, UserRole.ADMIN));
		when(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "subject-123"))
				.thenReturn(Optional.of(UserIdentity.link(linked, "https://issuer.example.com", "subject-123")));
		when(userRepository.existsByEmailAndIdNot(EmailAddress.of("after@example.com"), linked.getId())).thenReturn(false);
		stubEmailSynchronization(linked, "after@example.com");
		when(applicationSetupService.claimFirstLogin(linked)).thenReturn(linked);

		service.provision(identity("Provider Name", "Provider", "Name", "after@example.com"));

		assertThat(linked.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
		assertThat(linked.getFullName()).isEqualTo("Local Name");
		assertThat(linked.getJobRole()).isSameAs(jobRole);
		assertThat(linked.getManagerId()).isEqualTo(managerId);
		assertThat(linked.getTeamId()).isEqualTo(teamId);
		assertThat(linked.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void synchronizesLinkedUserWithoutRequiringANameClaim() {
		User linked = user("Local Name", "before@example.com", Set.of(UserRole.USER));
		when(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "subject-123"))
				.thenReturn(Optional.of(UserIdentity.link(linked, "https://issuer.example.com", "subject-123")));
		when(userRepository.existsByEmailAndIdNot(EmailAddress.of("after@example.com"), linked.getId())).thenReturn(false);
		stubEmailSynchronization(linked, "after@example.com");
		when(applicationSetupService.claimFirstLogin(linked)).thenReturn(linked);

		User provisioned = service.provision(new OidcIdentity(
				"https://issuer.example.com", "subject-123", "after@example.com", true, " ", null, null));

		assertThat(provisioned).isSameAs(linked);
		assertThat(linked.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
	}

	@Test
	void rejectsMissingIssuerSubjectVerifiedEmailOrUsableNameWithoutSavingAnything() {
		assertThatThrownBy(() -> service.provision(new OidcIdentity(null, "subject", "ada@example.com", true,
				"Ada", null, null))).isInstanceOf(InvalidOidcIdentityException.class);
		assertThatThrownBy(() -> service.provision(new OidcIdentity("https://issuer.example.com", " ", "ada@example.com", true,
				"Ada", null, null))).isInstanceOf(InvalidOidcIdentityException.class);
		assertThatThrownBy(() -> service.provision(new OidcIdentity("https://issuer.example.com", "subject", "ada@example.com", false,
				"Ada", null, null))).isInstanceOf(InvalidOidcIdentityException.class);
		assertThatThrownBy(() -> service.provision(new OidcIdentity("https://issuer.example.com", "subject", "not-an-email", true,
				"Ada", null, null))).isInstanceOf(InvalidOidcIdentityException.class);
		assertThatThrownBy(() -> service.provision(new OidcIdentity("https://issuer.example.com", "subject", "ada@example.com", true,
				" ", " ", " "))).isInstanceOf(InvalidOidcIdentityException.class);

		verify(userRepository, never()).save(any());
		verify(identityRepository, never()).save(any());
	}

	@Test
	void rejectsEmailMatchAlreadyLinkedToAnotherIdentityWithoutSavingAnything() {
		User linkedElsewhere = user("Existing User", "existing@example.com", Set.of(UserRole.USER));
		when(userRepository.findByEmail(EmailAddress.of("existing@example.com"))).thenReturn(Optional.of(linkedElsewhere));
		when(identityRepository.existsByUserId(linkedElsewhere.getId())).thenReturn(true);

		assertThatThrownBy(() -> service.provision(identity("Provider Name", "Provider", "Name", "existing@example.com")))
				.isInstanceOf(IdentityLinkConflictException.class);

		assertThat(linkedElsewhere.getEmail()).isEqualTo(EmailAddress.of("existing@example.com"));
		verify(userRepository, never()).save(any());
		verify(identityRepository, never()).save(any());
	}

	@Test
	void rejectsSynchronizedEmailOwnedByAnotherUserWithoutMutatingEitherRecord() {
		User linked = user("Linked User", "before@example.com", Set.of(UserRole.USER));
		when(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "subject-123"))
				.thenReturn(Optional.of(UserIdentity.link(linked, "https://issuer.example.com", "subject-123")));
		when(applicationSetupService.claimFirstLogin(linked)).thenReturn(linked);
		when(userRepository.existsByEmailAndIdNot(EmailAddress.of("owned@example.com"), linked.getId())).thenReturn(true);

		assertThatThrownBy(() -> service.provision(identity("Provider Name", "Provider", "Name", "owned@example.com")))
				.isInstanceOf(IdentityLinkConflictException.class);

		assertThat(linked.getEmail()).isEqualTo(EmailAddress.of("before@example.com"));
		verify(userRepository, never()).save(any());
		verify(identityRepository, never()).save(any());
	}

	@Test
	void declaresTransactionalProvisioning() throws Exception {
		Method method = AuthenticatedUserService.class.getMethod("provision", OidcIdentity.class);

		assertThat(AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class)).isNotNull();
	}

	private void stubEmailSynchronization(User linked, String email) {
		when(userRepository.synchronizeEmail(linked.getId(), EmailAddress.of(email))).thenAnswer(invocation -> {
			linked.synchronizeEmail(invocation.getArgument(1));
			return 1;
		});
		when(userRepository.findById(linked.getId())).thenReturn(Optional.of(linked));
	}

	private static OidcIdentity identity(String name, String givenName, String familyName, String email) {
		return new OidcIdentity("https://issuer.example.com", "subject-123", email, true, name, givenName, familyName);
	}

	private static User user(String fullName, String email, Set<UserRole> roles) {
		return User.create(fullName, EmailAddress.of(email), null, null, TEST_ROLE, roles);
	}
}
