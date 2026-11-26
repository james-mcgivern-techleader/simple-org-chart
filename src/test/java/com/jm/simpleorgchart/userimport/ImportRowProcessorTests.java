package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;

class ImportRowProcessorTests {

	private static final UUID EXISTING_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000101");
	private static final List<String> HEADERS = List.of(
			"Full name", "Email", "Manager email", "Team", "Role", "Supplier", "Admin");

	private final ImportRowProcessor processor = new ImportRowProcessor();

	@Test
	void normalizesEveryFieldWithItsPolicyAndDerivesCreateRoles() {
		ParsedImportSource csv = csv(
				row(2, "\u001c Ada  Lovelace \u001c", "\t ADA@EXAMPLE.COM \r", " Manager@Example.com ",
						"\u001c Research  and  Development \u001c", "\u001c Principal  Engineer \u001c",
						"\u00a0External\u00a0Partners\ufeff", " True "),
				row(3, "Grace Hopper", "grace@example.com", "", "", "Admiral", "", "FALSE"));

		ProcessedImportRows result = process(csv, ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.issues()).isEmpty();
		assertThat(result.candidates()).containsExactly(
				new ImportCandidate(2, null, "Ada  Lovelace", EmailAddress.of("ada@example.com"),
						EmailAddress.of("manager@example.com"), "Research  and  Development", "Principal  Engineer",
						"External\u00a0Partners", Set.of(USER, ADMIN)),
				new ImportCandidate(3, null, "Grace Hopper", EmailAddress.of("grace@example.com"), null, null,
						"Admiral", null, Set.of(USER)));
		assertThat(result.rows()).extracting(ProcessedImportRow::action)
				.containsExactly(UserImportRowAction.CREATE, UserImportRowAction.CREATE);
	}

	@Test
	void fixedFalseCreatesOrdinaryUsersWithoutReadingACell() {
		List<String> headers = HEADERS.subList(0, HEADERS.size() - 1);
		ParsedImportSource csv = new ParsedImportSource(FirstRow.HEADER, headers, headers.size(), List.of(
				row(2, "Ada", "ada@example.com", "", "", "Engineer", "")));
		UserImportMappings requested = new UserImportMappings(
				"{Full name}", "{Email}", "{Role}", "{Manager email}", "{Team}", "{Supplier}", null, false);
		MappingCompilationResult compilation = new ImportTemplateCompiler().compile(requested,
				new ParsedImportSource(FirstRow.HEADER, headers, headers.size(), List.of()));
		assertThat(compilation).isInstanceOf(MappingCompilationResult.Compiled.class);

		ProcessedImportRows result = processor.process(csv,
				((MappingCompilationResult.Compiled) compilation).mappings(), ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.issues()).isEmpty();
		assertThat(result.rows()).singleElement().extracting(row -> row.values().isAdmin()).isEqualTo(false);
		assertThat(result.candidates()).singleElement().satisfies(candidate ->
				assertThat(candidate.roles()).containsExactly(USER));
	}

	@Test
	void normalizesUnicodeWhitespaceOnlyManagerEmailToAbsent() {
		ProcessedImportRows result = process(csv(
				row(2, "Ada", "ada@example.com", "\u2003", "", "Engineer", "", "false")),
				ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.issues()).isEmpty();
		assertThat(result.candidates()).singleElement()
				.extracting(ImportCandidate::managerEmail).isNull();
	}

	@Test
	void stripsUnicodeWhitespaceAroundManagerEmailBeforeValidation() {
		ProcessedImportRows result = process(csv(
				row(2, "Ada", "ada@example.com", "\u2003manager@example.com\u2003", "", "Engineer", "", "false")),
				ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.issues()).isEmpty();
		assertThat(result.candidates()).singleElement()
				.extracting(ImportCandidate::managerEmail).isEqualTo(EmailAddress.of("manager@example.com"));
	}

	@Test
	void reportsRequiredAndInvalidValuesInFixedFieldOrder() {
		ParsedImportSource csv = csv(row(7, " \u001c ", "not-an-email", "also-not-an-email", "x".repeat(201), " \u001c ",
				"x".repeat(201), "yes"));

		ProcessedImportRows result = process(csv, ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.candidates()).isEmpty();
		assertThat(result.issues())
				.extracting(UserImportIssue::field, UserImportIssue::code)
				.containsExactly(
						tuple(UserImportField.FULL_NAME, UserImportIssueCode.REQUIRED_VALUE),
						tuple(UserImportField.EMAIL, UserImportIssueCode.INVALID_EMAIL),
						tuple(UserImportField.MANAGER_EMAIL, UserImportIssueCode.INVALID_EMAIL),
						tuple(UserImportField.TEAM_NAME, UserImportIssueCode.VALUE_TOO_LONG),
						tuple(UserImportField.JOB_ROLE_NAME, UserImportIssueCode.REQUIRED_VALUE),
						tuple(UserImportField.SUPPLIER_NAME, UserImportIssueCode.VALUE_TOO_LONG),
						tuple(UserImportField.IS_ADMIN, UserImportIssueCode.INVALID_BOOLEAN));
		assertFixedIssueContract(result.issues());
		assertThat(result.issues()).filteredOn(issue -> issue.field() == UserImportField.IS_ADMIN)
				.singleElement().extracting(UserImportIssue::sourceHeader).isEqualTo("Admin");
	}

	@Test
	void reportsBlankRequiredValuesSeparatelyFromInvalidValues() {
		ProcessedImportRows result = process(csv(row(2, " ", "\t", "", "", "\u001c", "", " \n ")),
				ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.issues())
				.extracting(UserImportIssue::field, UserImportIssue::code)
				.containsExactly(
						tuple(UserImportField.FULL_NAME, UserImportIssueCode.REQUIRED_VALUE),
						tuple(UserImportField.EMAIL, UserImportIssueCode.REQUIRED_VALUE),
						tuple(UserImportField.JOB_ROLE_NAME, UserImportIssueCode.REQUIRED_VALUE),
						tuple(UserImportField.IS_ADMIN, UserImportIssueCode.REQUIRED_VALUE));
	}

	@Test
	void acceptsTwoHundredUtf16CodeUnitsAndRejectsTwoHundredAndOneAfterNormalization() {
		String atLimit = "😀".repeat(100);
		String overLimit = atLimit + "x";
		ParsedImportSource csv = csv(
				row(2, " " + atLimit + " ", "limit@example.com", "", "\u001c" + atLimit + "\u001c",
						"\u001c" + atLimit + "\u001c", "\u00a0" + atLimit + "\ufeff", "false"),
				row(3, overLimit, "over@example.com", "", overLimit, overLimit, overLimit, "false"));

		ProcessedImportRows result = process(csv, ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.candidates()).singleElement().satisfies(candidate -> {
			assertThat(candidate.fullName()).isEqualTo(atLimit);
			assertThat(candidate.teamName()).isEqualTo(atLimit);
			assertThat(candidate.jobRoleName()).isEqualTo(atLimit);
			assertThat(candidate.supplierName()).isEqualTo(atLimit);
		});
		assertThat(result.issues())
				.extracting(UserImportIssue::recordNumber, UserImportIssue::field, UserImportIssue::code)
				.containsExactly(
						tuple(3L, UserImportField.FULL_NAME, UserImportIssueCode.VALUE_TOO_LONG),
						tuple(3L, UserImportField.TEAM_NAME, UserImportIssueCode.VALUE_TOO_LONG),
						tuple(3L, UserImportField.JOB_ROLE_NAME, UserImportIssueCode.VALUE_TOO_LONG),
						tuple(3L, UserImportField.SUPPLIER_NAME, UserImportIssueCode.VALUE_TOO_LONG));
	}

	@Test
	void appliesTheEmailLengthBoundaryBeforeAddressValidation() {
		String atLimit = "a".repeat(308) + "@example.com";
		String overLimit = "a".repeat(309) + "@example.com";

		ProcessedImportRows result = process(csv(
				row(2, "At Limit", atLimit, "", "", "Engineer", "", "false"),
				row(3, "Over Limit", overLimit, "", "", "Engineer", "", "false")),
				ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(atLimit).hasSize(320);
		assertThat(overLimit).hasSize(321);
		assertThat(result.candidates()).singleElement().extracting(ImportCandidate::email)
				.isEqualTo(EmailAddress.of(atLimit));
		assertThat(result.issues()).singleElement().satisfies(issue -> {
			assertThat(issue.recordNumber()).isEqualTo(3);
			assertThat(issue.field()).isEqualTo(UserImportField.EMAIL);
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.VALUE_TOO_LONG);
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"1", "yes", " true x ", "false!"})
	void rejectsValuesOutsideStrictCaseInsensitiveBooleans(String value) {
		ProcessedImportRows result = process(csv(row(2, "Ada", "ada@example.com", "", "", "Engineer", "", value)),
				ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.candidates()).isEmpty();
		assertThat(result.issues()).singleElement().satisfies(issue -> {
			assertThat(issue.field()).isEqualTo(UserImportField.IS_ADMIN);
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.INVALID_BOOLEAN);
		});
	}

	@Test
	void normalizesMultiMegabyteWhitespaceOnlyOptionalCellsWithoutOversizedValues() {
		ProcessedImportRows result = process(csv(row(2, "Ada", "ada@example.com", " ".repeat(2_000_000),
				"\u001c".repeat(2_000_000), "Engineer", "\u00a0".repeat(2_000_000), "false")),
				ExistingEmailStrategy.ERROR, emptySnapshot());

		assertThat(result.issues()).isEmpty();
		assertThat(result.candidates()).singleElement().satisfies(candidate -> {
			assertThat(candidate.managerEmail()).isNull();
			assertThat(candidate.teamName()).isNull();
			assertThat(candidate.supplierName()).isNull();
		});
	}

	@Test
	void errorStrategyReportsConflictAndDoesNotRenderLaterFields() {
		ProcessedImportRows result = process(csv(row(2, "x".repeat(201), " EXISTING@EXAMPLE.COM ", "bad", "x".repeat(201),
				"", "x".repeat(201), "yes")), ExistingEmailStrategy.ERROR, snapshotWithExistingUser());

		assertThat(result.candidates()).isEmpty();
		assertThat(result.issues()).singleElement().satisfies(issue -> {
			assertThat(issue.field()).isEqualTo(UserImportField.EMAIL);
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.EXISTING_EMAIL_CONFLICT);
		});
	}

	@Test
	void skipStrategyProducesNoCandidateOrIssuesForAnExistingIdentity() {
		ProcessedImportRows result = process(csv(row(2, "x".repeat(201), " existing@example.com ", "bad", "x".repeat(201),
				"", "x".repeat(201), "yes")), ExistingEmailStrategy.SKIP, snapshotWithExistingUser());

		assertThat(result.candidates()).isEmpty();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void replaceStrategyRequiresAFieldValidRowAndCarriesOnlyTheExistingId() {
		ParsedImportSource csv = csv(
				row(2, "Replacement", "existing@example.com", "", "Engineering", "Engineer", "", "true"),
				row(3, "Broken", " second@example.com ", "", "", "", "", "false"),
				row(4, "Created", "created@example.com", "", "", "Engineer", "", "false"));

		ProcessedImportRows result = process(csv, ExistingEmailStrategy.REPLACE, snapshotWithExistingUser());

		assertThat(result.candidates()).extracting(ImportCandidate::recordNumber, ImportCandidate::existingUserId)
				.containsExactly(tuple(2L, EXISTING_USER_ID), tuple(4L, null));
		assertThat(result.candidates().get(0).roles()).containsExactlyInAnyOrder(USER, ADMIN);
		assertThat(result.candidates().get(1).roles()).containsExactly(USER);
		assertThat(result.issues()).singleElement().satisfies(issue -> {
			assertThat(issue.recordNumber()).isEqualTo(3);
			assertThat(issue.field()).isEqualTo(UserImportField.JOB_ROLE_NAME);
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.REQUIRED_VALUE);
		});
	}

	@ParameterizedTest
	@EnumSource(ExistingEmailStrategy.class)
	void duplicateCsvIdentitiesTakePrecedenceOverEveryExistingEmailStrategy(ExistingEmailStrategy strategy) {
		ParsedImportSource csv = csv(
				row(2, "", " EXISTING@EXAMPLE.COM ", "bad", "x".repeat(201), "", "x".repeat(201), "yes"),
				row(3, "", "existing@example.com", "bad", "x".repeat(201), "", "x".repeat(201), "yes"),
				row(4, "Created", "created@example.com", "", "", "Engineer", "", "false"));

		ProcessedImportRows result = process(csv, strategy, snapshotWithExistingUser());

		assertThat(result.candidates()).singleElement().extracting(ImportCandidate::recordNumber).isEqualTo(4L);
		assertThat(result.issues())
				.extracting(UserImportIssue::recordNumber, UserImportIssue::field, UserImportIssue::code)
				.containsExactly(
						tuple(2L, UserImportField.EMAIL, UserImportIssueCode.DUPLICATE_CSV_EMAIL),
						tuple(3L, UserImportField.EMAIL, UserImportIssueCode.DUPLICATE_CSV_EMAIL));
	}

	@Test
	void resultAndCandidateCollectionsAreImmutableDefensiveCopies() {
		Set<UserRole> roles = new LinkedHashSet<>(Set.of(USER));
		ImportCandidate candidate = new ImportCandidate(2, null, "Ada", EmailAddress.of("ada@example.com"), null,
				null, "Engineer", null, roles);
		List<ImportCandidate> candidates = new ArrayList<>(List.of(candidate));
		List<UserImportIssue> issues = new ArrayList<>();
		List<ProcessedImportRow> rows = new ArrayList<>();
		ProcessedImportRows result = new ProcessedImportRows(rows, candidates, issues);

		roles.add(ADMIN);
		candidates.clear();
		rows.add(new ProcessedImportRow(2, UserImportRowAction.CREATE, null,
				new UserImportRowValues("Ada", "ada@example.com", null, null, "Engineer", null, false)));
		issues.add(issue(2, UserImportField.EMAIL, UserImportIssueCode.INVALID_EMAIL, null));

		assertThat(candidate.roles()).containsExactly(USER);
		assertThat(result.candidates()).containsExactly(candidate);
		assertThat(result.rows()).isEmpty();
		assertThat(result.issues()).isEmpty();
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> result.candidates().add(candidate));
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> candidate.roles().add(ADMIN));
	}

	private ProcessedImportRows process(ParsedImportSource csv, ExistingEmailStrategy strategy, UserImportSnapshot snapshot) {
		return processor.process(csv, compiledMappings(), strategy, snapshot);
	}

	private static ParsedImportSource csv(CsvImportRow... rows) {
		return new ParsedImportSource(FirstRow.HEADER, HEADERS, HEADERS.size(), List.of(rows));
	}

	private static CsvImportRow row(long recordNumber, String... values) {
		return new CsvImportRow(recordNumber, List.of(values));
	}

	private static CompiledImportMappings compiledMappings() {
		UserImportMappings requested = new UserImportMappings(
				"{Full name}", "{Email}", "{Role}", "{Manager email}", "{Team}", "{Supplier}", "Admin");
		MappingCompilationResult result = new ImportTemplateCompiler().compile(requested,
				new ParsedImportSource(FirstRow.HEADER, HEADERS, HEADERS.size(), List.of()));
		if (result instanceof MappingCompilationResult.Compiled compiled) {
			return compiled.mappings();
		}
		fail("Expected mappings to compile: " + result);
		throw new AssertionError("unreachable");
	}

	private static UserImportSnapshot emptySnapshot() {
		return ImportTestFixtures.snapshot(List.of(), List.of(), List.of());
	}

	private static UserImportSnapshot snapshotWithExistingUser() {
		StoredPerson existing = new StoredPerson(EXISTING_USER_ID, "Existing",
				EmailAddress.of("existing@example.com"), null, null, null, null, Set.of(USER),
				UserOnboardingState.PROVISIONED);
		StoredPerson second = new StoredPerson(
				UUID.fromString("00000000-0000-0000-0000-000000000102"), "Second",
				EmailAddress.of("second@example.com"), null, null, null, null, Set.of(USER),
				UserOnboardingState.PROVISIONED);
		return ImportTestFixtures.snapshot(List.of(existing, second), List.of(), List.of());
	}

	private static void assertFixedIssueContract(List<UserImportIssue> issues) {
		assertThat(issues).allSatisfy(issue -> {
			assertThat(issue.phase()).isEqualTo(UserImportIssuePhase.ROW);
			assertThat(issue.message()).isEqualTo(issue.code().message());
		});
	}

	private static UserImportIssue issue(long recordNumber, UserImportField field, UserImportIssueCode code,
			String sourceHeader) {
		return new UserImportIssue(code, UserImportIssuePhase.ROW, recordNumber, field, sourceHeader, code.message());
	}

	private static org.assertj.core.groups.Tuple tuple(Object... values) {
		return org.assertj.core.groups.Tuple.tuple(values);
	}
}
