package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.SetupAccess;
import com.jm.simpleorgchart.setup.SetupStatus;
import com.jm.simpleorgchart.setup.SetupStep;

import tools.jackson.databind.json.JsonMapper;

class SessionControllerTests {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final ApplicationSetupService setupService = mock(ApplicationSetupService.class);
	private final SessionController controller = new SessionController(userRepository, setupService);
	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Test
	void returnsExactAnonymousPayload() throws Exception {
		assertThat(jsonMapper.writeValueAsString(controller.session(null)))
				.isEqualTo("{\"authenticated\":false}");
	}

	@Test
	void returnsOnlyFrontendSafeLocalUserDataForAuthenticatedSession() throws Exception {
		User user = User.provision(
				"Ada Lovelace", EmailAddress.of("ada@example.com"), Set.of(UserRole.USER, UserRole.ADMIN));
		LocalOidcUser principal = new LocalOidcUser(user.getId(), mock(OidcUser.class));
		Authentication authentication = mock(Authentication.class);
		when(authentication.isAuthenticated()).thenReturn(true);
		when(authentication.getPrincipal()).thenReturn(principal);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(setupService.statusFor(user.getId())).thenReturn(Optional.empty());

		String json = jsonMapper.writeValueAsString(controller.session(authentication));

		assertThat(json).isEqualTo("{\"authenticated\":true,\"user\":{\"id\":\"%s\",\"fullName\":\"Ada Lovelace\",\"email\":\"ada@example.com\",\"roles\":[\"ADMIN\",\"USER\"]},\"profileComplete\":false}"
				.formatted(user.getId()));
		assertThat(json).doesNotContain("claims", "token", "jobRole", "managerId", "teamId");
	}

	@Test
	void returnsCompletedProfileStateForAuthenticatedSession() throws Exception {
		User user = User.create(
				"Ada Lovelace", EmailAddress.of("ada@example.com"), null, null,
				com.jm.simpleorgchart.jobrole.JobRole.create("Engineer"), Set.of(UserRole.USER));
		user.completeProfile();
		Authentication authentication = authentication(user);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(setupService.statusFor(user.getId())).thenReturn(Optional.empty());

		assertThat(jsonMapper.writeValueAsString(controller.session(authentication)))
				.contains("\"profileComplete\":true");
	}

	@Test
	void returnsIncompleteProfileStateForProfilePendingSession() throws Exception {
		User user = User.create(
				"Ada Lovelace", EmailAddress.of("ada@example.com"), null, null,
				JobRole.create("Engineer"), Set.of(UserRole.USER));
		Authentication authentication = authentication(user);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(setupService.statusFor(user.getId())).thenReturn(Optional.empty());

		assertThat(user.getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(jsonMapper.writeValueAsString(controller.session(authentication)))
				.contains("\"profileComplete\":false");
	}

	@Test
	void returnsOwnerProgressAndHidesAllProgressFromWaitingUsers() throws Exception {
		User user = User.provision("Ada Lovelace", EmailAddress.of("ada@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN));
		Authentication authentication = authentication(user);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		java.util.UUID roleId = java.util.UUID.randomUUID();
		when(setupService.statusFor(user.getId())).thenReturn(Optional.of(
				new SetupStatus(SetupAccess.OWNER, SetupStep.TEAM, roleId, null)));
		assertThat(jsonMapper.writeValueAsString(controller.session(authentication)))
				.contains("\"setup\":{\"access\":\"OWNER\",\"step\":\"TEAM\",\"jobRoleId\":\"" + roleId + "\"}");

		when(setupService.statusFor(user.getId())).thenReturn(Optional.of(SetupStatus.waiting()));
		String waiting = jsonMapper.writeValueAsString(controller.session(authentication));
		assertThat(waiting).contains("\"setup\":{\"access\":\"WAITING\"}")
				.doesNotContain("step", "jobRoleId", "teamId", "ownerUserId");
	}

	private static Authentication authentication(User user) {
		LocalOidcUser principal = new LocalOidcUser(user.getId(), mock(OidcUser.class));
		Authentication authentication = mock(Authentication.class);
		when(authentication.isAuthenticated()).thenReturn(true);
		when(authentication.getPrincipal()).thenReturn(principal);
		return authentication;
	}
}
