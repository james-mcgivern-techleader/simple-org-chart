package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.history.OrganisationBaselineService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

@ExtendWith(MockitoExtension.class)
class ApplicationSetupServiceTests {

	@Mock
	private ApplicationSetupRepository repository;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	@Mock private OrganisationBaselineService baselineService;

	@Test
	void firstLoginClaimsSetupAndGrantsAdministratorRole() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		User user = user(Set.of(UserRole.USER));
		when(organisationWriteGuard.lock()).thenReturn(organisationWrite);
		when(organisationWrite.setup()).thenReturn(setup);

		User claimed = new ApplicationSetupService(repository, organisationWriteGuard, baselineService).claimFirstLogin(user);

		assertThat(claimed).isSameAs(user);
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(setup.getOwnerUserId()).isEqualTo(user.getId());
		assertThat(setup.getStep()).isEqualTo(SetupStep.JOB_ROLE);
		verify(organisationWrite).markChanged();
	}

	@Test
	void laterLoginDoesNotReceiveAdministratorRole() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(user(Set.of(UserRole.USER)).getId());
		User laterUser = user(Set.of(UserRole.USER));
		when(organisationWriteGuard.lock()).thenReturn(organisationWrite);
		when(organisationWrite.setup()).thenReturn(setup);

		new ApplicationSetupService(repository, organisationWriteGuard, baselineService).claimFirstLogin(laterUser);

		assertThat(laterUser.getRoles()).containsExactly(UserRole.USER);
		assertThat(setup.getOwnerUserId()).isNotEqualTo(laterUser.getId());
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void grantingRolePreservesRequiredUserRoleAndProfileFields() {
		User user = User.create("Ada Lovelace", EmailAddress.of("ada@example.com"), UUID.randomUUID(),
				"Supplier Ltd", Set.of(UserRole.USER));

		user.grantRole(UserRole.ADMIN);

		assertThat(user.getFullName()).isEqualTo("Ada Lovelace");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("ada@example.com"));
		assertThat(user.getSupplierName()).isEqualTo("Supplier Ltd");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void reportsOwnerWaitingAndCompletedAccessWithoutLeakingProgress() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(owner);
		setup.recordJobRole(UUID.randomUUID());
		when(repository.findSingleton()).thenReturn(Optional.of(setup));
		ApplicationSetupService service = new ApplicationSetupService(repository, organisationWriteGuard, baselineService);

		SetupStatus ownerStatus = service.statusFor(owner).orElseThrow();
		assertThat(ownerStatus.access()).isEqualTo(SetupAccess.OWNER);
		assertThat(ownerStatus.step()).isEqualTo(SetupStep.TEAM);
		assertThat(ownerStatus.jobRoleId()).isEqualTo(setup.getJobRoleId());

		SetupStatus waiting = service.statusFor(UUID.randomUUID()).orElseThrow();
		assertThat(waiting.access()).isEqualTo(SetupAccess.WAITING);
		assertThat(waiting.step()).isNull();
		assertThat(waiting.jobRoleId()).isNull();
		assertThat(waiting.teamId()).isNull();
		assertThat(service.isComplete()).isFalse();

		setup.skipTeam();
		setup.complete();
		assertThat(service.statusFor(owner)).isEmpty();
		assertThat(service.isComplete()).isTrue();
	}

	private static User user(Set<UserRole> roles) {
		return User.provision("Example User", EmailAddress.of("user@example.com"), roles);
	}
}
