package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleNotFoundException;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.team.TeamService;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTests {

	@Mock
	private UserRepository userRepository;

	@Mock
	private TeamService teamService;

	@Mock
	private JobRoleService jobRoleService;

	@Mock
	private ReportingLineValidator reportingLineValidator;

	private UserProfileService service;
	private final Instant completionTime = Instant.parse("2026-10-26T10:00:00Z");

	@BeforeEach
	void setUp() {
		service = new UserProfileService(
				userRepository,
				teamService,
				jobRoleService,
				reportingLineValidator,
				Clock.fixed(completionTime, ZoneOffset.UTC));
	}

	@Test
	void getsOnlyTheAuthenticatedUsersProfile() {
		User user = user();
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		assertThat(service.get(user.getId())).isSameAs(user);
	}

	@Test
	void updatesEditableFieldsWhilePreservingEmailAndRoles() {
		User user = user();
		User manager = User.create(
				"Manager", EmailAddress.of("manager@example.com"), null, null, null, Set.of(UserRole.USER));
		Team team = Team.create("Platform", "#123456");
		JobRole jobRole = JobRole.create("Engineer");
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(teamService.get(team.getId())).thenReturn(team);
		when(jobRoleService.get(jobRole.getId())).thenReturn(jobRole);

		User updated = service.update(user.getId(), new UserProfileCommand(
				"Updated Name", manager.getId(), team.getId(), jobRole.getId(), "  External Partners Ltd  "));

		assertThat(updated.getFullName()).isEqualTo("Updated Name");
		assertThat(updated.getManagerId()).isEqualTo(manager.getId());
		assertThat(updated.getTeamId()).isEqualTo(team.getId());
		assertThat(updated.getJobRole()).isSameAs(jobRole);
		assertThat(updated.getEmail()).isEqualTo(EmailAddress.of("person@example.com"));
		assertThat(updated.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(updated.getSupplierName()).isEqualTo("External Partners Ltd");
		InOrder validationOrder = inOrder(reportingLineValidator, teamService, jobRoleService);
		validationOrder.verify(reportingLineValidator).validate(user.getId(), manager.getId());
		validationOrder.verify(teamService).get(team.getId());
		validationOrder.verify(jobRoleService).get(jobRole.getId());
	}

	@Test
	void clearsNullableProfileFields() {
		JobRole currentRole = JobRole.create("Director");
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), UUID.randomUUID(), UUID.randomUUID(), currentRole,
				Set.of(UserRole.USER));
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		service.update(user.getId(), new UserProfileCommand("Person", null, null, null));

		assertThat(user.getManagerId()).isNull();
		assertThat(user.getTeamId()).isNull();
		assertThat(user.getJobRole()).isNull();
		verify(teamService, never()).get(org.mockito.ArgumentMatchers.any());
		verify(jobRoleService, never()).get(org.mockito.ArgumentMatchers.any());
		verify(reportingLineValidator).validate(user.getId(), null);
		assertThat(user.getProfileCompletedAt()).isEqualTo(completionTime);
	}

	@Test
	void successfulLaterProfileSavePreservesTheFirstCompletionTime() {
		User user = user();
		Instant firstCompletion = completionTime.minusSeconds(60);
		user.completeProfile(firstCompletion);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		service.update(user.getId(), new UserProfileCommand("Person", null, null, null));

		assertThat(user.getProfileCompletedAt()).isEqualTo(firstCompletion);
	}

	@Test
	void rejectsTheAuthenticatedUserAsTheirOwnManager() {
		User user = user();
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.update(user.getId(), new UserProfileCommand(
				"Person", user.getId(), null, null)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A user cannot be their own manager");
		verifyNoInteractions(reportingLineValidator);
	}

	@Test
	void rejectsAnUnchangedLegacySelfManager() {
		User user = user();
		user.replaceProfile("Person", user.getId(), null, null);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.update(user.getId(), new UserProfileCommand(
				"Changed Name", user.getId(), null, null)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A user cannot be their own manager");

		assertThat(user.getFullName()).isEqualTo("Person");
		assertThat(user.getProfileCompletedAt()).isNull();
		verifyNoInteractions(reportingLineValidator);
	}

	@Test
	void rejectsUnknownManagerWithoutChangingTheProfile() {
		User user = user();
		UUID missingManagerId = UUID.randomUUID();
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		doThrow(new UserNotFoundException(missingManagerId)).when(reportingLineValidator)
				.validate(user.getId(), missingManagerId);

		assertThatThrownBy(() -> service.update(user.getId(), new UserProfileCommand(
				"Changed Name", missingManagerId, null, null)))
				.isInstanceOf(UserNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Person");
		assertThat(user.getProfileCompletedAt()).isNull();
	}

	@Test
	void rejectsUnchangedUnresolvedManager() {
		UUID managerId = UUID.randomUUID();
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), managerId, null, null, Set.of(UserRole.USER));
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		doThrow(new UserNotFoundException(managerId)).when(reportingLineValidator)
				.validate(user.getId(), managerId);

		assertThatThrownBy(() -> service.update(
				user.getId(), new UserProfileCommand("Updated Name", managerId, null, null)))
				.isInstanceOf(UserNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Person");
		assertThat(user.getManagerId()).isEqualTo(managerId);
	}

	@Test
	void validatesAnUnchangedResolvedManager() {
		UUID managerId = UUID.randomUUID();
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), managerId, null, null, Set.of(UserRole.USER));
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		service.update(user.getId(), new UserProfileCommand("Updated Name", managerId, null, null));

		verify(reportingLineValidator).validate(user.getId(), managerId);
		assertThat(user.getFullName()).isEqualTo("Updated Name");
	}

	@Test
	void reportingCycleLeavesEveryProfileFieldUnchanged() {
		JobRole originalRole = JobRole.create("Original Role");
		UUID originalManagerId = UUID.randomUUID();
		UUID originalTeamId = UUID.randomUUID();
		User user = User.create(
				"Original Name",
				EmailAddress.of("person@example.com"),
				originalManagerId,
				originalTeamId,
				originalRole,
				"Original Supplier",
				Set.of(UserRole.USER, UserRole.ADMIN));
		UUID proposedManagerId = UUID.randomUUID();
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		doThrow(new ReportingCycleException()).when(reportingLineValidator)
				.validate(user.getId(), proposedManagerId);

		assertThatThrownBy(() -> service.update(user.getId(), new UserProfileCommand(
				"Changed Name", proposedManagerId, UUID.randomUUID(), UUID.randomUUID(), "Changed Supplier")))
				.isInstanceOf(ReportingCycleException.class);

		assertThat(user.getFullName()).isEqualTo("Original Name");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("person@example.com"));
		assertThat(user.getManagerId()).isEqualTo(originalManagerId);
		assertThat(user.getTeamId()).isEqualTo(originalTeamId);
		assertThat(user.getJobRole()).isSameAs(originalRole);
		assertThat(user.getSupplierName()).isEqualTo("Original Supplier");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(user.getProfileCompletedAt()).isNull();
		verifyNoInteractions(teamService, jobRoleService);
	}

	@Test
	void rejectsUnchangedUnresolvedTeam() {
		UUID teamId = UUID.randomUUID();
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), null, teamId, null, Set.of(UserRole.USER));
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(teamService.get(teamId)).thenThrow(new TeamNotFoundException(teamId));

		assertThatThrownBy(() -> service.update(
				user.getId(), new UserProfileCommand("Updated Name", null, teamId, null)))
				.isInstanceOf(TeamNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Person");
		assertThat(user.getTeamId()).isEqualTo(teamId);
	}

	@Test
	void rejectsUnknownTeamWithoutChangingTheProfile() {
		User user = user();
		UUID missingTeamId = UUID.randomUUID();
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(teamService.get(missingTeamId)).thenThrow(new TeamNotFoundException(missingTeamId));

		assertThatThrownBy(() -> service.update(user.getId(), new UserProfileCommand(
				"Changed Name", null, missingTeamId, null)))
				.isInstanceOf(TeamNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Person");
		assertThat(user.getTeamId()).isNull();
		assertThat(user.getProfileCompletedAt()).isNull();
	}

	@Test
	void rejectsUnknownJobRoleWithoutChangingTheProfile() {
		User user = user();
		UUID missingJobRoleId = UUID.randomUUID();
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
		when(jobRoleService.get(missingJobRoleId)).thenThrow(new JobRoleNotFoundException(missingJobRoleId));

		assertThatThrownBy(() -> service.update(user.getId(), new UserProfileCommand(
				"Changed Name", null, null, missingJobRoleId)))
				.isInstanceOf(JobRoleNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Person");
		assertThat(user.getJobRole()).isNull();
		assertThat(user.getProfileCompletedAt()).isNull();
	}

	@Test
	void declaresReadOnlyQueriesAndTransactionalUpdate() throws Exception {
		Transactional classTransaction = AnnotatedElementUtils.findMergedAnnotation(
				UserProfileService.class,
				Transactional.class);
		assertThat(classTransaction).isNotNull();
		assertThat(classTransaction.readOnly()).isTrue();

		Method method = UserProfileService.class.getMethod("update", UUID.class, UserProfileCommand.class);
		Transactional transaction = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);
		assertThat(transaction).isNotNull();
		assertThat(transaction.readOnly()).isFalse();
	}

	private static User user() {
		return User.create(
				"Person",
				EmailAddress.of("person@example.com"),
				null,
				null,
				null,
				Set.of(UserRole.USER, UserRole.ADMIN));
	}
}
