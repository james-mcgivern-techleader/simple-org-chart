package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;

class ApplicationSetupAuthorizationTests {

	private final ApplicationSetupService setupService = mock(ApplicationSetupService.class);
	private final LocalUserAuthorization localUsers = mock(LocalUserAuthorization.class);
	private final ApplicationSetupAuthorization authorization =
			new ApplicationSetupAuthorization(setupService, localUsers);

	@Test
	void ownerCanReadAndRunSetupButCannotMutateNormally() {
		Authentication authentication = authentication();
		UUID id = ((LocalOidcUser) authentication.getPrincipal()).localUserId();
		when(localUsers.isKnown(authentication)).thenReturn(true);
		when(setupService.statusFor(id)).thenReturn(Optional.of(
				new SetupStatus(SetupAccess.OWNER, SetupStep.JOB_ROLE, null, null)));
		when(setupService.isComplete()).thenReturn(false);

		assertThat(authorization.canRead(authentication)).isTrue();
		assertThat(authorization.canRunSetup(authentication)).isTrue();
		assertThat(authorization.canMutateNormally(authentication)).isFalse();
	}

	@Test
	void waitingUserIsHeldUntilSetupCompletes() {
		Authentication authentication = authentication();
		UUID id = ((LocalOidcUser) authentication.getPrincipal()).localUserId();
		when(localUsers.isKnown(authentication)).thenReturn(true);
		when(setupService.statusFor(id)).thenReturn(Optional.of(SetupStatus.waiting()));
		when(setupService.isComplete()).thenReturn(false, true);

		assertThat(authorization.canRead(authentication)).isFalse();
		assertThat(authorization.canRunSetup(authentication)).isFalse();
		assertThat(authorization.canMutateNormally(authentication)).isTrue();
	}

	private static Authentication authentication() {
		Authentication authentication = mock(Authentication.class);
		when(authentication.getPrincipal()).thenReturn(mock(LocalOidcUser.class));
		when(((LocalOidcUser) authentication.getPrincipal()).localUserId()).thenReturn(UUID.randomUUID());
		return authentication;
	}
}
