package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static com.jm.simpleorgchart.userimport.ExistingEmailStrategy.ERROR;
import static com.jm.simpleorgchart.userimport.ExistingEmailStrategy.REPLACE;
import static com.jm.simpleorgchart.userimport.ExistingEmailStrategy.SKIP;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.ADMINISTRATOR_REQUIRED;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.DUPLICATE_CSV_EMAIL;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.EXISTING_EMAIL_CONFLICT;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.INVALID_EMAIL;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.INVALID_BOOLEAN;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.MANAGER_NOT_FOUND;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.MISSING_MAPPING;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.REQUIRED_VALUE;
import static com.jm.simpleorgchart.userimport.UserImportOverwriteField.ADMINISTRATOR;
import static com.jm.simpleorgchart.userimport.UserImportOverwriteField.FULL_NAME;
import static com.jm.simpleorgchart.userimport.UserImportOverwriteField.JOB_ROLE;
import static com.jm.simpleorgchart.userimport.UserImportOverwriteField.MANAGER;
import static com.jm.simpleorgchart.userimport.UserImportOverwriteField.SUPPLIER_NAME;
import static com.jm.simpleorgchart.userimport.UserImportOverwriteField.TEAM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;

class UserImportPreviewEvaluationTests {

	private static final String HEADER = "Name,Email,Job,Manager,Team,Supplier,Admin\n";
	private static final UserImportMappings MAPPINGS = new UserImportMappings(
			"{Name}", "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}", "Admin");
	private static final UUID ACTOR_ID = id(1);
	private static final UUID EXISTING_ID = id(2);
	private static final UUID OLD_TEAM_ID = id(101);
	private static final UUID OLD_JOB_ID = id(201);
	private static final UUID ACTOR_JOB_ID = id(202);

	private final UserImportEngine engine = new UserImportEngine();

	@Test
	void createExposesEveryNormalizedSubmittedValue() {
		UserImportPreviewEvaluation result = evaluate(ERROR,
				" Ada  Lovelace , ADA@EXAMPLE.COM , Scientist ,, Research , Acme , true\n");

		assertThat(result.valid()).isTrue();
		assertThat(result.rows()).containsExactly(new UserImportRowResult(2, UserImportRowAction.CREATE, null,
				new UserImportRowValues("Ada  Lovelace", "ada@example.com", null, "Research", "Scientist",
						"Acme", true),
				List.of(), List.of()));
		assertThat(result.proposal()).isPresent();
	}

	@Test
	void replacementListsEveryEffectiveChangedFieldInPublicOrder() {
		UserImportPreviewEvaluation result = evaluate(REPLACE,
				"New Name,existing@example.com,New Role,,New Team,New Supplier,false\n");

		assertThat(result.rows()).singleElement().satisfies(row -> {
			assertThat(row.action()).isEqualTo(UserImportRowAction.REPLACE);
			assertThat(row.existingUserId()).isEqualTo(EXISTING_ID);
			assertThat(row.overwriteFields()).containsExactly(
					FULL_NAME, MANAGER, TEAM, JOB_ROLE, SUPPLIER_NAME, ADMINISTRATOR);
			assertThat(row.errorCodes()).isEmpty();
		});
	}

	@Test
	void noOpReplacementRemainsReplaceWithNoOverwriteFields() {
		UserImportPreviewEvaluation result = evaluate(REPLACE,
				"Existing,existing@example.com,Old Role,actor@example.com,Old Team,Old Supplier,true\n");

		assertThat(result.rows()).singleElement().satisfies(row -> {
			assertThat(row.action()).isEqualTo(UserImportRowAction.REPLACE);
			assertThat(row.existingUserId()).isEqualTo(EXISTING_ID);
			assertThat(row.overwriteFields()).isEmpty();
		});
	}

	@Test
	void skipShortCircuitsRemainingFieldsAndStaysSuccessful() {
		UserImportPreviewEvaluation result = evaluate(SKIP,
				"Ignored,actor@example.com,Ignored,not-an-email,Ignored,,maybe\n");

		assertThat(result.valid()).isTrue();
		assertThat(result.rows()).singleElement().satisfies(row -> {
			assertThat(row.action()).isEqualTo(UserImportRowAction.SKIP);
			assertThat(row.existingUserId()).isEqualTo(ACTOR_ID);
			assertThat(row.values()).isEqualTo(new UserImportRowValues(
					null, "actor@example.com", null, null, null, null, null));
			assertThat(row.overwriteFields()).isEmpty();
			assertThat(row.errorCodes()).isEmpty();
		});
	}

	@Test
	void errorConflictShortCircuitsRemainingFieldsAndExposesExistingIdentity() {
		UserImportPreviewEvaluation result = evaluate(ERROR,
				"Ignored,actor@example.com,Ignored,not-an-email,Ignored,,maybe\n");

		assertThat(result.valid()).isFalse();
		assertThat(result.rows()).containsExactly(new UserImportRowResult(2, UserImportRowAction.INVALID, ACTOR_ID,
				new UserImportRowValues(null, "actor@example.com", null, null, null, null, null),
				List.of(), List.of(EXISTING_EMAIL_CONFLICT)));
	}

	@Test
	void duplicateRowsShortCircuitBeforeExistingClassification() {
		UserImportPreviewEvaluation result = evaluate(REPLACE,
				"Ignored,actor@example.com,Ignored,bad,Ignored,,maybe\n"
						+ "Also ignored, ACTOR@EXAMPLE.COM ,Ignored,bad,Ignored,,maybe\n");

		assertThat(result.rows()).allSatisfy(row -> {
			assertThat(row.action()).isEqualTo(UserImportRowAction.INVALID);
			assertThat(row.existingUserId()).isNull();
			assertThat(row.values()).isEqualTo(new UserImportRowValues(
					null, "actor@example.com", null, null, null, null, null));
			assertThat(row.errorCodes()).containsExactly(DUPLICATE_CSV_EMAIL);
		});
	}

	@Test
	void partiallyInvalidRowRetainsSuccessfullyInterpretedSiblingValues() {
		UserImportPreviewEvaluation result = evaluate(ERROR,
				"New Person,new@example.com,Scientist,not-an-email,Research,Acme,false\n");

		assertThat(result.rows()).containsExactly(new UserImportRowResult(2, UserImportRowAction.INVALID, null,
				new UserImportRowValues("New Person", "new@example.com", null, "Research", "Scientist", "Acme", false),
				List.of(), List.of(INVALID_EMAIL)));
		assertThat(result.newTeams()).isEmpty();
		assertThat(result.newJobRoles()).isEmpty();
	}

	@Test
	void catalogueReviewCountsCanonicalReferencesFromApplicableRowsInProposedOrder() {
		UserImportPreviewEvaluation result = evaluate(ERROR,
				"First,first@example.com,New Role,second@example.com, New Team ,,false\n"
						+ "Second,second@example.com,new role,actor@example.com,new team,,true\n"
						+ "Existing,third@example.com,Old Role,,Old Team,,false\n"
						+ "Broken,not-an-email,Ignored Role,,Ignored Team,,false\n");

		assertThat(result.newTeams()).containsExactly(
				new UserImportTeamReview("New Team", "#ffffff", 2));
		assertThat(result.newJobRoles()).containsExactly(
				new UserImportJobRoleReview("New Role", 2));
		assertThat(result.proposedAdministratorCount()).isEqualTo(3);
	}

	@Test
	void skippedRowsDoNotCreateOrReferenceCatalogueReviewEntries() {
		UserImportPreviewEvaluation result = evaluate(SKIP,
				"Ignored,actor@example.com,Ignored Role,,Ignored Team,,false\n"
						+ "Good,good@example.com,Old Role,,Old Team,,false\n");

		assertThat(result.newTeams()).isEmpty();
		assertThat(result.newJobRoles()).isEmpty();
	}

	@Test
	void fixedAdministratorMappingCountsTheCompleteResolvedOrganisation() {
		UserImportMappings fixedAdministrator = new UserImportMappings(
				"{Name}", "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}", null, true);

		UserImportPreviewEvaluation result = engine.evaluate(source(
				"New,new@example.com,Old Role,,Old Team,,\n"), fixedAdministrator, ERROR, ACTOR_ID, snapshot());

		assertThat(result.proposedAdministratorCount()).isEqualTo(3);
	}

	@Test
	void columnModeStillRejectsNonBooleanText() {
		UserImportPreviewEvaluation result = evaluate(ERROR,
				"New Person,new@example.com,Scientist,,Research,Acme,yes\n");

		assertThat(result.rows()).singleElement().satisfies(row -> {
			assertThat(row.action()).isEqualTo(UserImportRowAction.INVALID);
			assertThat(row.values().isAdmin()).isNull();
			assertThat(row.errorCodes()).containsExactly(INVALID_BOOLEAN);
		});
		assertThat(result.issues()).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(INVALID_BOOLEAN);
			assertThat(issue.sourceHeader()).isEqualTo("Admin");
			assertThat(issue.sourceColumn()).isNull();
		});
	}

	@Test
	void mappingFailureReturnsNoRowsOrCatalogueProposals() {
		UserImportMappings missingName = new UserImportMappings(
				null, "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}", "Admin");

		UserImportPreviewEvaluation result = engine.evaluate(source(
				"New,new@example.com,Scientist,,Research,,false\n"), missingName, ERROR, ACTOR_ID, snapshot());

		assertThat(result.rows()).isEmpty();
		assertThat(result.issues()).extracting(UserImportIssue::code).containsExactly(MISSING_MAPPING);
		assertThat(result.newTeams()).isEmpty();
		assertThat(result.newJobRoles()).isEmpty();
		assertThat(result.proposal()).isEmpty();
	}

	@Test
	void namedReportingErrorMarksOnlyItsRowInvalidAndRetainsSafeCatalogueProposals() {
		UserImportPreviewEvaluation result = evaluate(ERROR,
				"Broken,broken@example.com,New Role,missing@example.com,New Team,,false\n"
						+ "Good,good@example.com,Old Role,actor@example.com,Old Team,,false\n");

		assertThat(result.rows()).extracting(UserImportRowResult::action)
				.containsExactly(UserImportRowAction.INVALID, UserImportRowAction.CREATE);
		assertThat(result.rows().getFirst().errorCodes()).containsExactly(MANAGER_NOT_FOUND);
		assertThat(result.rows().getLast().errorCodes()).isEmpty();
		assertThat(result.newTeams()).containsExactly(
				new UserImportTeamReview("New Team", "#ffffff", 0));
		assertThat(result.newJobRoles()).containsExactly(
				new UserImportJobRoleReview("New Role", 0));
		assertThat(result.proposal()).isEmpty();
	}

	@Test
	void globalAdministratorErrorLeavesRowActionsIntactButInvalidatesPreview() {
		UserImportPreviewEvaluation result = engine.evaluate(source(
				"New,new@example.com,New Role,,New Team,,false\n"), MAPPINGS, ERROR, ACTOR_ID, snapshotWithoutAdmin());

		assertThat(result.rows()).singleElement().satisfies(row -> {
			assertThat(row.action()).isEqualTo(UserImportRowAction.CREATE);
			assertThat(row.errorCodes()).isEmpty();
		});
		assertThat(result.issues()).extracting(UserImportIssue::code).containsExactly(ADMINISTRATOR_REQUIRED);
		assertThat(result.newTeams()).containsExactly(
				new UserImportTeamReview("New Team", "#ffffff", 1));
		assertThat(result.newJobRoles()).containsExactly(
				new UserImportJobRoleReview("New Role", 1));
		assertThat(result.proposedAdministratorCount()).isZero();
		assertThat(result.valid()).isFalse();
		assertThat(result.proposal()).isEmpty();
	}

	@Test
	void rowsAndErrorsHaveDeterministicOrderAndEqualInputsYieldEqualValues() {
		ParsedImportSource source = source(
				",bad,Old Role,,, ,false\n"
						+ "Good,good@example.com,Old Role,missing@example.com,Old Team,,false\n");

		UserImportPreviewEvaluation first = engine.evaluate(source, MAPPINGS, ERROR, ACTOR_ID, snapshot());
		UserImportPreviewEvaluation second = engine.evaluate(source, MAPPINGS, ERROR, ACTOR_ID, snapshot());

		assertThat(first).isEqualTo(second);
		assertThat(first.hashCode()).isEqualTo(second.hashCode());
		assertThat(first.rows()).extracting(UserImportRowResult::recordNumber).containsExactly(2L, 3L);
		assertThat(first.issues()).extracting(UserImportIssue::recordNumber, UserImportIssue::code)
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple(2L, REQUIRED_VALUE),
						org.assertj.core.groups.Tuple.tuple(2L, INVALID_EMAIL),
						org.assertj.core.groups.Tuple.tuple(3L, MANAGER_NOT_FOUND));
		assertThat(first.rows().getFirst().errorCodes()).containsExactly(REQUIRED_VALUE, INVALID_EMAIL);
	}

	@Test
	void resultCollectionsAreImmutableDefensiveCopies() {
		UserImportRowResult row = new UserImportRowResult(2, UserImportRowAction.CREATE, null,
				new UserImportRowValues("New", "new@example.com", null, null, "Old Role", null, false),
				new ArrayList<>(), new ArrayList<>());
		List<UserImportRowResult> rows = new ArrayList<>(List.of(row));
		UserImportPreviewEvaluation evaluation = new UserImportPreviewEvaluation(
				rows, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
				0, java.util.Optional.empty());
		rows.clear();

		assertThat(evaluation.rows()).containsExactly(row);
		assertThatThrownBy(() -> evaluation.rows().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> row.overwriteFields().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> row.errorCodes().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	private UserImportPreviewEvaluation evaluate(ExistingEmailStrategy strategy, String rows) {
		return engine.evaluate(source(rows), MAPPINGS, strategy, ACTOR_ID, snapshot());
	}

	private static ParsedImportSource source(String rows) {
		CsvParsingResult result = new CsvImportParser().parse(
				(HEADER + rows).getBytes(StandardCharsets.UTF_8), FirstRow.HEADER);
		if (result instanceof CsvParsingResult.Parsed parsed) {
			return parsed.source();
		}
		fail("Expected CSV to parse: " + result);
		throw new AssertionError("unreachable");
	}

	private static UserImportSnapshot snapshot() {
		return snapshot(true, true);
	}

	private static UserImportSnapshot snapshotWithoutAdmin() {
		return snapshot(false, false);
	}

	private static UserImportSnapshot snapshot(boolean actorAdmin, boolean existingAdmin) {
		StoredPerson actor = new StoredPerson(ACTOR_ID, "Actor", email("actor"), null, null,
				ACTOR_JOB_ID, null, actorAdmin ? Set.of(USER, ADMIN) : Set.of(USER), COMPLETE);
		StoredPerson existing = new StoredPerson(EXISTING_ID, "Existing", email("existing"), ACTOR_ID,
				OLD_TEAM_ID, OLD_JOB_ID, "Old Supplier", existingAdmin ? Set.of(USER, ADMIN) : Set.of(USER), COMPLETE);
		return ImportTestFixtures.snapshot(List.of(actor, existing),
				List.of(new ImportTeamSnapshot(OLD_TEAM_ID, "Old Team", "#112233")),
				List.of(new ImportJobRoleSnapshot(OLD_JOB_ID, "Old Role"),
						new ImportJobRoleSnapshot(ACTOR_JOB_ID, "Actor Role")));
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}

	private static EmailAddress email(String local) {
		return EmailAddress.of(local + "@example.com");
	}
}
