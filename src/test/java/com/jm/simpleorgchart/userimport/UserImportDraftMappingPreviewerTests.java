package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;

class UserImportDraftMappingPreviewerTests {

	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private final UserImportDraftMappingPreviewer previewer = new UserImportDraftMappingPreviewer();

	@Test
	void rendersAtMostFiveNormalizedSamplesThroughTheSameGrammarAsTheEngine() {
		ParsedImportSource source = headedSource(List.of(
				row(2, "  Ada ", " Lovelace  ", " ADA", " Engineer ", "\u00a0Acme\ufeff"),
				row(3, "Grace", "Hopper", "GRACE", "Admiral", "Navy"),
				row(4, "Alan", "Turing", "alan", "Scientist", "Bletchley"),
				row(5, "Katherine", "Johnson", "katherine", "Mathematician", "NASA"),
				row(6, "Dorothy", "Vaughan", "dorothy", "Manager", "NASA"),
				row(7, "Mary", "Jackson", "mary", "Engineer", "NASA")));
		UserImportMappings mappings = new UserImportMappings(
				"Dr {First} {Last}", "{Login}@EXAMPLE.COM", "{Role}", null, null, "{Supplier}", null, true);

		UserImportDraftMappingPreview preview = previewer.preview(
				source, new UserImportDraftSettings(mappings, ExistingEmailStrategy.ERROR));

		assertThat(preview.issues()).isEmpty();
		assertThat(preview.samples().get(UserImportField.FULL_NAME))
				.containsExactly("Dr   Ada   Lovelace", "Dr Grace Hopper", "Dr Alan Turing",
						"Dr Katherine Johnson", "Dr Dorothy Vaughan");
		assertThat(preview.samples().get(UserImportField.EMAIL))
				.containsExactly("ada@example.com", "grace@example.com", "alan@example.com",
						"katherine@example.com", "dorothy@example.com");
		assertThat(preview.samples().get(UserImportField.SUPPLIER_NAME))
				.containsExactly("Acme", "Navy", "Bletchley", "NASA", "NASA");
		assertThat(preview.samples().get(UserImportField.IS_ADMIN))
				.containsExactly("true", "true", "true", "true", "true");
		assertThat(preview.samples().get(UserImportField.MANAGER_EMAIL)).isEmpty();
		assertThat(preview.samples().get(UserImportField.TEAM_NAME)).isEmpty();

		UserImportPreviewEvaluation engine = new UserImportEngine().evaluate(
				source, mappings, ExistingEmailStrategy.ERROR, ACTOR_ID, snapshot());
		assertThat(engine.rows()).hasSize(6);
		assertThat(preview.samples().get(UserImportField.FULL_NAME))
				.containsExactlyElementsOf(engine.rows().stream().limit(5)
						.map(result -> result.values().fullName()).toList());
		assertThat(preview.samples().get(UserImportField.EMAIL))
				.containsExactlyElementsOf(engine.rows().stream().limit(5)
						.map(result -> result.values().email()).toList());
		assertThat(preview.samples().get(UserImportField.SUPPLIER_NAME))
				.containsExactlyElementsOf(engine.rows().stream().limit(5)
						.map(result -> result.values().supplierName()).toList());
	}

	@Test
	void invalidAndMissingFieldsDoNotPreventValidSiblingSamples() {
		ParsedImportSource source = headedSource(List.of(row(2, "Ada", "Lovelace", "ada", "Engineer", "Acme")));
		UserImportMappings mappings = new UserImportMappings(
				"{Missing}", "{Login}@example.com", null, null, null, null, null, false);

		UserImportDraftMappingPreview preview = previewer.preview(
				source, new UserImportDraftSettings(mappings, ExistingEmailStrategy.SKIP));

		assertThat(preview.samples().get(UserImportField.FULL_NAME)).isEmpty();
		assertThat(preview.samples().get(UserImportField.EMAIL)).containsExactly("ada@example.com");
		assertThat(preview.samples().get(UserImportField.IS_ADMIN)).containsExactly("false");
		assertThat(preview.issues())
				.extracting(UserImportIssue::field, UserImportIssue::code)
				.containsExactly(
						tuple(UserImportField.FULL_NAME, UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER),
						tuple(UserImportField.JOB_ROLE_NAME, UserImportIssueCode.MISSING_MAPPING));
		assertThat(preview.issues()).allSatisfy(issue -> {
			assertThat(issue.message()).isEqualTo(issue.code().message());
			assertThat(issue.message()).doesNotContain("Missing");
		});
	}

	@ParameterizedTest
	@CsvSource({
			"'{First', INVALID_TEMPLATE",
			"'#{', INVALID_COLUMN_REFERENCE",
			"'#{abc}', INVALID_COLUMN_REFERENCE"
	})
	void malformedDraftExpressionsReturnSanitizedIssuesWithoutSuppressingSiblingSamples(
			String malformedExpression,
			UserImportIssueCode expectedCode) {
		ParsedImportSource source = headedSource(List.of(
				row(2, "Ada", "Lovelace", "ada", "Engineer", "Acme")));
		ParsedImportSource expectedSource = headedSource(List.of(
				row(2, "Ada", "Lovelace", "ada", "Engineer", "Acme")));
		UserImportMappings mappings = new UserImportMappings(
				malformedExpression, "{Login}@example.com", "{Role}", null, null, null, null, false);
		UserImportDraftSettings settings = new UserImportDraftSettings(mappings, ExistingEmailStrategy.SKIP);
		UserImportDraftSettings expectedSettings = new UserImportDraftSettings(mappings, ExistingEmailStrategy.SKIP);

		UserImportDraftMappingPreview preview = previewer.preview(source, settings);

		assertThat(preview.samples().get(UserImportField.FULL_NAME)).isEmpty();
		assertThat(preview.samples().get(UserImportField.EMAIL)).containsExactly("ada@example.com");
		assertThat(preview.samples().get(UserImportField.JOB_ROLE_NAME)).containsExactly("Engineer");
		assertThat(preview.samples().get(UserImportField.IS_ADMIN)).containsExactly("false");
		assertThat(preview.issues()).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(expectedCode);
			assertThat(issue.phase()).isEqualTo(UserImportIssuePhase.MAPPING);
			assertThat(issue.recordNumber()).isNull();
			assertThat(issue.field()).isEqualTo(UserImportField.FULL_NAME);
			assertThat(issue.sourceHeader()).isNull();
			assertThat(issue.sourceColumn()).isNull();
			assertThat(issue.message()).isEqualTo(expectedCode.message());
			assertThat(issue.message()).doesNotContain(malformedExpression);
		});
		assertThat(source).isEqualTo(expectedSource);
		assertThat(settings).isEqualTo(expectedSettings);
	}

	@Test
	void reportsOverlongRenderedSamplesWithoutLosingOtherFieldResults() {
		ParsedImportSource source = headedSource(List.of(row(
				2, "x".repeat(201), "Lovelace", "ada", "Engineer", "Acme")));
		UserImportMappings mappings = new UserImportMappings(
				"{First}", "{Login}@example.com", "{Role}", null, null, null, null, true);

		UserImportDraftMappingPreview preview = previewer.preview(
				source, new UserImportDraftSettings(mappings, ExistingEmailStrategy.ERROR));

		assertThat(preview.samples().get(UserImportField.FULL_NAME)).isEmpty();
		assertThat(preview.samples().get(UserImportField.EMAIL)).containsExactly("ada@example.com");
		assertThat(preview.issues()).containsExactly(new UserImportIssue(
				UserImportIssueCode.VALUE_TOO_LONG, UserImportIssuePhase.ROW, 2L,
				UserImportField.FULL_NAME, null, UserImportIssueCode.VALUE_TOO_LONG.message()));
	}

	@Test
	void defensivelyCopiesThePerFieldSamplesAndIssues() {
		java.util.ArrayList<String> fieldSamples = new java.util.ArrayList<>(List.of("Ada"));
		java.util.EnumMap<UserImportField, List<String>> samples = new java.util.EnumMap<>(UserImportField.class);
		samples.put(UserImportField.FULL_NAME, fieldSamples);
		java.util.ArrayList<UserImportIssue> issues = new java.util.ArrayList<>();
		UserImportDraftMappingPreview preview = new UserImportDraftMappingPreview(samples, issues);

		fieldSamples.clear();
		samples.clear();
		issues.add(new UserImportIssue(UserImportIssueCode.MISSING_MAPPING, UserImportIssuePhase.MAPPING,
				null, UserImportField.EMAIL, null, UserImportIssueCode.MISSING_MAPPING.message()));

		assertThat(preview.samples()).containsEntry(UserImportField.FULL_NAME, List.of("Ada"));
		assertThat(preview.issues()).isEmpty();
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> preview.samples().put(UserImportField.EMAIL, List.of()));
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> preview.samples().get(UserImportField.FULL_NAME).clear());
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> preview.issues().clear());
	}

	private static ParsedImportSource headedSource(List<CsvImportRow> rows) {
		List<String> headers = List.of("First", "Last", "Login", "Role", "Supplier");
		return new ParsedImportSource(FirstRow.HEADER, headers, headers.size(), rows);
	}

	private static CsvImportRow row(long recordNumber, String... values) {
		return new CsvImportRow(recordNumber, List.of(values));
	}

	private static UserImportSnapshot snapshot() {
		UUID jobRoleId = UUID.fromString("00000000-0000-0000-0000-000000000101");
		StoredPerson actor = new StoredPerson(
				ACTOR_ID, "Actor", EmailAddress.of("actor@example.com"), null, null, jobRoleId, null,
				Set.of(USER, ADMIN), COMPLETE);
		return ImportTestFixtures.snapshot(
				List.of(actor), List.of(), List.of(new ImportJobRoleSnapshot(jobRoleId, "Existing role")));
	}
}
