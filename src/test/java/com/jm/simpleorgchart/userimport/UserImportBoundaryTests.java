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
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;

class UserImportBoundaryTests {

	@Test
	void exposesTheFixedImportEnumsAndIssueMessages() {
		assertThat(FirstRow.values()).containsExactly(FirstRow.HEADER, FirstRow.DATA);
		assertThat(ExistingEmailStrategy.values()).containsExactly(ExistingEmailStrategy.ERROR, ExistingEmailStrategy.REPLACE,
				ExistingEmailStrategy.SKIP);
		assertThat(UserImportIssuePhase.values()).containsExactly(UserImportIssuePhase.FILE, UserImportIssuePhase.MAPPING,
				UserImportIssuePhase.ROW, UserImportIssuePhase.PROPOSED_STATE);
		assertThat(UserImportField.values()).containsExactly(UserImportField.FULL_NAME, UserImportField.EMAIL,
				UserImportField.MANAGER_EMAIL, UserImportField.TEAM_NAME, UserImportField.JOB_ROLE_NAME,
				UserImportField.SUPPLIER_NAME, UserImportField.IS_ADMIN);
		assertThat(UserImportIssueCode.values()).containsExactly(
				UserImportIssueCode.FILE_TOO_LARGE,
				UserImportIssueCode.INVALID_UTF8,
				UserImportIssueCode.EMPTY_FILE,
				UserImportIssueCode.MALFORMED_CSV,
				UserImportIssueCode.TOO_MANY_ROWS,
				UserImportIssueCode.NO_DATA_ROWS,
				UserImportIssueCode.BLANK_HEADER,
				UserImportIssueCode.DUPLICATE_HEADER,
				UserImportIssueCode.INCONSISTENT_COLUMN_COUNT,
				UserImportIssueCode.MISSING_MAPPING,
				UserImportIssueCode.MULTIPLE_ADMINISTRATOR_MAPPINGS,
				UserImportIssueCode.INVALID_TEMPLATE,
				UserImportIssueCode.MAPPING_TOO_COMPLEX,
				UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER,
				UserImportIssueCode.UNKNOWN_DIRECT_COLUMN,
				UserImportIssueCode.INVALID_COLUMN_REFERENCE,
				UserImportIssueCode.COLUMN_OUT_OF_RANGE,
				UserImportIssueCode.HEADER_REFERENCE_NOT_ALLOWED,
				UserImportIssueCode.REQUIRED_VALUE,
				UserImportIssueCode.VALUE_TOO_LONG,
				UserImportIssueCode.INVALID_EMAIL,
				UserImportIssueCode.INVALID_BOOLEAN,
				UserImportIssueCode.DUPLICATE_CSV_EMAIL,
				UserImportIssueCode.EXISTING_EMAIL_CONFLICT,
				UserImportIssueCode.MANAGER_NOT_FOUND,
				UserImportIssueCode.SELF_MANAGER,
				UserImportIssueCode.REPORTING_CYCLE,
				UserImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED,
				UserImportIssueCode.ADMINISTRATOR_REQUIRED);
		assertThat(UserImportIssueCode.values()).extracting(UserImportIssueCode::message).containsExactly(
				"CSV file must not exceed 5 MB",
				"CSV file must be UTF-8",
				"CSV file must contain at least one record",
				"CSV file is malformed",
				"CSV file must not contain more than 1,000 data rows",
				"CSV file must contain at least one data row",
				"CSV headers must not be blank",
				"CSV headers must be unique ignoring case",
				"CSV rows must match the header column count",
				"Required import mapping is missing",
				"Administrator mapping must use either a source column or a fixed value",
				"Import mapping template is invalid",
				"Import mapping template is too complex",
				"Import mapping references an unknown header",
				"Import mapping references an unknown direct column",
				"Positional column reference is invalid",
				"Positional column reference is outside the CSV column range",
				"Header references require FirstRow.HEADER",
				"Required import value is blank",
				"Import value exceeds the maximum length",
				"Import email value is invalid",
				"Administrator value must be true or false",
				"Email appears more than once in the CSV",
				"Email already belongs to an existing user",
				"Manager email does not resolve to a user",
				"A user cannot be their own manager",
				"Reporting line would create a cycle",
				"An administrator cannot remove their own administrative access",
				"Import must leave at least one administrator");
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
	void requestsUseContentBasedValueEquality() {
		UserImportRequest first = requestWith("email\n".getBytes(UTF_8));
		UserImportRequest second = requestWith("email\n".getBytes(UTF_8));

		assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
	}

	@Test
	void requestSupportsAnExplicitFirstRowModeAndLegacyConstructionDefaultsToHeader() {
		byte[] bytes = "email\n".getBytes(UTF_8);
		UserImportRequest legacy = requestWith(bytes);
		UserImportRequest data = new UserImportRequest(bytes, FirstRow.DATA,
				legacy.mappings(), legacy.existingEmailStrategy(), legacy.actorId(), legacy.snapshot());

		assertThat(legacy.firstRow()).isEqualTo(FirstRow.HEADER);
		assertThat(data.firstRow()).isEqualTo(FirstRow.DATA);
		assertThat(data).isNotEqualTo(legacy);
	}

	@Test
	void parsedSourcesRejectInvalidStructuralStates() {
		CsvImportRow widthOne = new CsvImportRow(1L, List.of("Ada"));

		assertThatNullPointerException().isThrownBy(() -> new ParsedImportSource(null, List.of(), 1, List.of(widthOne)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ParsedImportSource(FirstRow.HEADER, List.of(), 1, List.of(widthOne)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ParsedImportSource(FirstRow.DATA, List.of("Name"), 1, List.of(widthOne)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ParsedImportSource(FirstRow.HEADER, List.of(" Name "), 1, List.of(widthOne)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ParsedImportSource(FirstRow.HEADER, List.of("Name"), 0, List.of(widthOne)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ParsedImportSource(FirstRow.HEADER, List.of("Name", "Email"), 2,
						List.of(widthOne)));
	}

	@Test
	void snapshotDefensivelyCopiesEveryCollection() {
		Set<com.jm.simpleorgchart.user.UserRole> roles = new HashSet<>(Set.of(USER));
		UUID positionId = ImportTestFixtures.positionId(ACTOR_ID);
		ImportUserSnapshot user = new ImportUserSnapshot(ACTOR_ID, "Actor", EmailAddress.of("actor@example.com"), positionId, null, roles, UserOnboardingState.COMPLETE);
		List<ImportUserSnapshot> users = new ArrayList<>(List.of(user));
		List<ImportPositionSnapshot> positions = new ArrayList<>(List.of(new ImportPositionSnapshot(positionId, null, TEAM_ID, JOB_ROLE_ID)));
		List<ImportTeamSnapshot> teams = new ArrayList<>(List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")));
		List<ImportJobRoleSnapshot> jobRoles = new ArrayList<>(List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer")));
		UserImportSnapshot snapshot = new UserImportSnapshot(users, positions, teams, jobRoles);
		users.clear();
		positions.clear();
		teams.clear();
		jobRoles.clear();
		roles.add(ADMIN);
		assertThat(snapshot.users()).containsExactly(user);
		assertThat(snapshot.positions()).hasSize(1);
		assertThat(snapshot.teams()).hasSize(1);
		assertThat(snapshot.jobRoles()).hasSize(1);
		assertThat(user.roles()).containsExactly(USER);
		assertThatIllegalArgumentException().isThrownBy(() -> new ImportUserSnapshot(ACTOR_ID, "Actor", EmailAddress.of("actor@example.com"), positionId, null, null, UserOnboardingState.COMPLETE));
		assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> snapshot.users().add(user));
		assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> snapshot.positions().clear());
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
	void legacySevenArgumentMappingsDefaultFixedValueToNull() {
		UserImportMappings mappings = new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Admin");

		assertThat(mappings.fixedIsAdmin()).isNull();
		assertThat(mappings.isAdminColumn()).isEqualTo("Admin");
	}

	@Test
	void allowsOnlyProvisionedSnapshotUsersToLackAJobRole() {
		assertThatCode(() -> snapshotWith(provisionedUser(null))).doesNotThrowAnyException();
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(completeUser(null)));
	}

	@Test
	void rejectsDuplicateIdsEmailsAndCatalogueKeys() {
		StoredPerson actor = completeUser(JOB_ROLE_ID);
		StoredPerson duplicateId = new StoredPerson(ACTOR_ID, "Another", EmailAddress.of("another@example.com"), null,
				TEAM_ID, JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE);
		StoredPerson duplicateEmail = new StoredPerson(UUID.randomUUID(), "Another", EmailAddress.of("actor@example.com"), null,
				TEAM_ID, JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE);

		assertThatIllegalArgumentException().isThrownBy(() -> ImportTestFixtures.snapshot(List.of(actor, duplicateId),
				List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")), List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer"))));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportTestFixtures.snapshot(List.of(actor, duplicateEmail),
				List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")), List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer"))));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportTestFixtures.snapshot(List.of(actor),
				List.of(new ImportTeamSnapshot(TEAM_ID, " Engineering ", "#112233"), new ImportTeamSnapshot(UUID.randomUUID(), "engineering", "#445566")),
				List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer"))));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportTestFixtures.snapshot(List.of(actor),
				List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")),
				List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, " Engineer "), new ImportJobRoleSnapshot(UUID.randomUUID(), "engineer"))));
	}

	@Test
	void rejectsBrokenReferencesAndMissingUserRole() {
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new StoredPerson(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), UUID.randomUUID(), TEAM_ID, JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE)));
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new StoredPerson(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), null, UUID.randomUUID(), JOB_ROLE_ID, null, Set.of(USER), UserOnboardingState.COMPLETE)));
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new StoredPerson(ACTOR_ID, "Actor",
				EmailAddress.of("actor@example.com"), null, TEAM_ID, UUID.randomUUID(), null, Set.of(USER), UserOnboardingState.COMPLETE)));
		assertThatIllegalArgumentException().isThrownBy(() -> snapshotWith(new StoredPerson(ACTOR_ID, "Actor",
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

	@Test
	void issuesKeepNamedHeadersAndOneBasedColumnsDistinct() {
		UserImportIssue named = new UserImportIssue(UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER,
				UserImportIssuePhase.MAPPING, null, UserImportField.FULL_NAME, "Name", null,
				UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER.message());
		UserImportIssue positional = new UserImportIssue(UserImportIssueCode.COLUMN_OUT_OF_RANGE,
				UserImportIssuePhase.MAPPING, null, UserImportField.FULL_NAME, null, 7,
				UserImportIssueCode.COLUMN_OUT_OF_RANGE.message());
		UserImportIssue legacy = new UserImportIssue(UserImportIssueCode.INVALID_EMAIL,
				UserImportIssuePhase.ROW, 2L, UserImportField.EMAIL, "Email",
				UserImportIssueCode.INVALID_EMAIL.message());

		assertThat(named.sourceHeader()).isEqualTo("Name");
		assertThat(named.sourceColumn()).isNull();
		assertThat(positional.sourceHeader()).isNull();
		assertThat(positional.sourceColumn()).isEqualTo(7);
		assertThat(legacy.sourceHeader()).isEqualTo("Email");
		assertThat(legacy.sourceColumn()).isNull();
	}
}
