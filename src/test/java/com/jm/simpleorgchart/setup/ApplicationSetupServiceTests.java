package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

@ExtendWith(MockitoExtension.class)
class ApplicationSetupServiceTests {

	@Mock
	private ApplicationSetupRepository repository;

	@Test
	void firstLoginClaimsSetupAndGrantsAdministratorRole() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		User user = user(Set.of(UserRole.USER));
		when(repository.findSingletonForUpdate()).thenReturn(Optional.of(setup));

		User claimed = new ApplicationSetupService(repository).claimFirstLogin(user);

		assertThat(claimed).isSameAs(user);
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(setup.getOwnerUserId()).isEqualTo(user.getId());
		assertThat(setup.getStep()).isEqualTo(SetupStep.JOB_ROLE);
	}

	@Test
	void laterLoginDoesNotReceiveAdministratorRole() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(user(Set.of(UserRole.USER)).getId());
		User laterUser = user(Set.of(UserRole.USER));
		when(repository.findSingletonForUpdate()).thenReturn(Optional.of(setup));

		new ApplicationSetupService(repository).claimFirstLogin(laterUser);

		assertThat(laterUser.getRoles()).containsExactly(UserRole.USER);
		assertThat(setup.getOwnerUserId()).isNotEqualTo(laterUser.getId());
	}

	@Test
	void grantingRolePreservesRequiredUserRoleAndProfileFields() {
		User user = User.create("Ada Lovelace", EmailAddress.of("ada@example.com"), null, null, null,
				"Supplier Ltd", Set.of(UserRole.USER));

		user.grantRole(UserRole.ADMIN);

		assertThat(user.getFullName()).isEqualTo("Ada Lovelace");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("ada@example.com"));
		assertThat(user.getSupplierName()).isEqualTo("Supplier Ltd");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	private static User user(Set<UserRole> roles) {
		return User.create("Example User", EmailAddress.of("user@example.com"), null, null, null, roles);
	}
}
