package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.ACTOR_ID;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.JOB_ROLE_ID;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.TEAM_ID;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.completeUser;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.provisionedUser;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.requestWith;
import static com.jm.simpleorgchart.userimport.UserImportFixtures.snapshotWith;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;

class UserImportBoundaryTests {

	@Test
	void exposesTheFixedImportEnumsAndIssueMessages() {
		assertThat(ExistingEmailStrategy.values()).containsExactly(ExistingEmailStrategy.ERROR, ExistingEmailStrategy.REPLACE,
				ExistingEmailStrategy.SKIP);
		assertThat(UserImportIssuePhase.values()).containsExactly(UserImportIssuePhase.FILE, UserImportIssuePhase.MAPPING,
				UserImportIssuePhase.ROW, UserImportIssuePhase.PROPOSED_STATE);
		assertThat(UserImportField.values()).containsExactly(UserImportField.FULL_NAME, UserImportField.EMAIL,
				UserImportField.MANAGER_EMAIL, UserImportField.TEAM_NAME, UserImportField.JOB_ROLE_NAME,
				UserImportField.SUPPLIER_NAME, UserImportField.IS_ADMIN);
		assertThat(UserImportIssueCode.FILE_TOO_LARGE.message()).isEqualTo("CSV file must not exceed 5 MB");
		assertThat(UserImportIssueCode.ADMINISTRATOR_REQUIRED.message()).isEqualTo("Import must leave at least one administrator");
	}

	@Test
	void requestDefensivelyCopiesCsvBytes() {
		byte[] bytes = "email\n".getBytes(UTF_8);
		UserImportRequest request = requestWith(bytes);

		bytes[0] = 'X';
		byte[] returned = request.csvBytes();
		returned[0] = 'Y';

		assertThat(request.csvBytes()).containsExactly("email\n".getBytes(UTF_8));
	}

	@Test
	void snapshotDefensivelyCopiesEveryCollection() {
		ImportUserSnapshot user = completeUser(JOB_ROLE_ID);
		List<ImportUserSnapshot> users = new ArrayList<>(List.of(user));
		List<ImportTeamSnapshot> teams = new ArrayList<>(List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")));
		List<ImportJobRoleSnapshot> jobRoles = new ArrayList<>(List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer")));
		UserImportSnapshot snapshot = new UserImportSnapshot(users, teams, jobRoles);

		users.clear();
		teams.clear();
		jobRoles.clear();

		assertThat(snapshot.users()).containsExactly(user);
		assertThat(snapshot.teams()).hasSize(1);
		assertThat(snapshot.jobRoles()).hasSize(1);
		assertThatIllegalArgumentException().isThrownBy(() -> new ImportUserSnapshot(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), null, TEAM_ID, JOB_ROLE_ID, null, null, UserOnboardingState.COMPLETE));
		assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> snapshot.users().add(user));
		assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> user.roles().add(ADMIN));
	}

	@Test
	void boundaryValuesHaveStableValueEquality() {
		assertThat(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233"))
				.isEqualTo(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233"));
		assertThat(new UserImportMappings("{{full_name}}", "{{email}}", "{{job_role}}", null, null, null, null))
				.isEqualTo(new UserImportMappings("{{full_name}}", "{{email}}", "{{job_role}}", null, null, null, null));
	}

	@Test
	void allowsOnlyProvisionedSnapshotUsersToLackAJobRole() {
		assertThatCode(() -> snapshotWith(provisionedUser(null))).doesNotThrowAnyException();
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(completeUser(null)));
	}

	@Test
	void rejectsDuplicateIdsEmailsAndCatalogueKeys() {
		ImportUserSnapshot actor = completeUser(JOB_ROLE_ID);
		ImportUserSnapshot duplicateId = new ImportUserSnapshot(ACTOR_ID, "Another", EmailAddress.of("another@example.com"), null,
				TEAM_ID, JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE);
		ImportUserSnapshot duplicateEmail = new ImportUserSnapshot(UUID.randomUUID(), "Another", EmailAddress.of("actor@example.com"), null,
				TEAM_ID, JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE);

		assertThatIllegalArgumentException().isThrownBy(() -> new UserImportSnapshot(List.of(actor, duplicateId),
				List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")), List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer"))));
		assertThatIllegalArgumentException().isThrownBy(() -> new UserImportSnapshot(List.of(actor, duplicateEmail),
				List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")), List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer"))));
		assertThatIllegalArgumentException().isThrownBy(() -> new UserImportSnapshot(List.of(actor),
				List.of(new ImportTeamSnapshot(TEAM_ID, " Engineering ", "#112233"), new ImportTeamSnapshot(UUID.randomUUID(), "engineering", "#445566")),
				List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer"))));
		assertThatIllegalArgumentException().isThrownBy(() -> new UserImportSnapshot(List.of(actor),
				List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")),
				List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, " Engineer "), new ImportJobRoleSnapshot(UUID.randomUUID(), "engineer"))));
	}

	@Test
	void rejectsBrokenReferencesAndMissingUserRole() {
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new ImportUserSnapshot(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), UUID.randomUUID(), TEAM_ID, JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE)));
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new ImportUserSnapshot(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), null, UUID.randomUUID(), JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE)));
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new ImportUserSnapshot(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), null, TEAM_ID, UUID.randomUUID(), null, Set.of(USER), UserOnboardingState.COMPLETE)));
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new ImportUserSnapshot(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), null, TEAM_ID, JOB_ROLE_ID, null, Set.of(ADMIN), UserOnboardingState.COMPLETE)));
	}

	@Test
	void rejectsRequestActorMissingFromSnapshot() {
		assertThatIllegalArgumentException().isThrownBy(() -> new UserImportRequest("email\n".getBytes(UTF_8),
				new UserImportMappings("{{full_name}}", "{{email}}", "{{job_role}}", null, null, null, null),
				ExistingEmailStrategy.ERROR, UUID.randomUUID(), snapshotWith(completeUser(JOB_ROLE_ID))));
	}

	@Test
	void ordersIssuesByPhaseLocationAndCode() {
		UserImportIssue file = new UserImportIssue(UserImportIssueCode.EMPTY_FILE, UserImportIssuePhase.FILE, null, null, null, "x");
		UserImportIssue row = new UserImportIssue(UserImportIssueCode.INVALID_EMAIL, UserImportIssuePhase.ROW, 2L,
				UserImportField.EMAIL, "Email", "x");
		UserImportIssue earlierCode = new UserImportIssue(UserImportIssueCode.INVALID_BOOLEAN, UserImportIssuePhase.ROW, 2L,
				UserImportField.EMAIL, "Email", "x");

		assertThat(List.of(earlierCode, row, file).stream().sorted(UserImportIssue.ORDER)).containsExactly(file, row, earlierCode);
	}
}
