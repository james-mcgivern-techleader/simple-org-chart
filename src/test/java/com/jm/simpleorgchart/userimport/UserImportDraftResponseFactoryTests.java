package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserImportDraftResponseFactoryTests {

	private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000022");

	@Test
	void describesHeadedColumnsWithNamedTokensAndFiveRawSourceSamples() {
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.HEADER, List.of("First name", "Email"), 2, List.of(
						row(2, "Ada", "ada@example.com"),
						row(3, "Grace", "grace@example.com"),
						row(4, "Alan", "alan@example.com"),
						row(5, "Katherine", "katherine@example.com"),
						row(6, "Dorothy", "dorothy@example.com"),
						row(7, "Mary", "mary@example.com")));
		UserImportDraftSettings settings = new UserImportDraftSettings(
				new UserImportMappings("{First name}", "{Email}", null, null, null, null, null, false),
				ExistingEmailStrategy.REPLACE);
		StoredUserImportDraft draft = new StoredUserImportDraft(DRAFT_ID, ACTOR_ID, source, settings, 3);
		UserImportDraftMappingPreview mapping = new UserImportDraftMappingPreviewer().preview(source, settings);

		UserImportDraftResponse response = new UserImportDraftResponseFactory()
				.create(new UserImportDraftView(draft, mapping));

		assertThat(response.id()).isEqualTo(DRAFT_ID);
		assertThat(response.etag()).isEqualTo(UserImportDraftEtag.from(draft));
		assertThat(response.firstRow()).isEqualTo(FirstRow.HEADER);
		assertThat(response.parsedRowCount()).isEqualTo(6);
		assertThat(response.columns()).containsExactly(
				new UserImportDraftResponse.Column(1, "First name", "{First name}",
						List.of("Ada", "Grace", "Alan", "Katherine", "Dorothy")),
				new UserImportDraftResponse.Column(2, "Email", "{Email}",
						List.of("ada@example.com", "grace@example.com", "alan@example.com",
								"katherine@example.com", "dorothy@example.com")));
		assertThat(response.settings()).isEqualTo(settings);
		assertThat(response.mappingSamples().get(UserImportField.FULL_NAME))
				.containsExactly("Ada", "Grace", "Alan", "Katherine", "Dorothy");
		assertThat(response.mappingSamples().get(UserImportField.IS_ADMIN))
				.containsExactly("false", "false", "false", "false", "false");
		assertThat(response.mappingErrors()).singleElement().satisfies(error -> {
			assertThat(error.code()).isEqualTo(UserImportIssueCode.MISSING_MAPPING);
			assertThat(error.field()).isEqualTo(UserImportField.JOB_ROLE_NAME);
			assertThat(error.message()).isEqualTo("Required import mapping is missing");
		});
	}

	@Test
	void describesHeaderlessColumnsWithOneBasedPositionalTokens() {
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.DATA, List.of(), 2, List.of(row(1, "Ada", "ada@example.com")));
		StoredUserImportDraft draft = new StoredUserImportDraft(
				DRAFT_ID, ACTOR_ID, source, UserImportDraftSettings.blank(), 0);
		UserImportDraftMappingPreview mapping = new UserImportDraftMappingPreviewer()
				.preview(source, draft.settings());

		UserImportDraftResponse response = new UserImportDraftResponseFactory()
				.create(new UserImportDraftView(draft, mapping));

		assertThat(response.columns()).containsExactly(
				new UserImportDraftResponse.Column(1, null, "#{1}", List.of("Ada")),
				new UserImportDraftResponse.Column(2, null, "#{2}", List.of("ada@example.com")));
	}

	@Test
	void emittedTokensRoundTripHeadersContainingNamedGrammarMetacharacters() {
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.HEADER, List.of("{Name}", "Left{brace", "Right}brace", "Plain"), 4,
				List.of(row(2, "wrapped", "left", "right", "plain")));
		StoredUserImportDraft draft = new StoredUserImportDraft(
				DRAFT_ID, ACTOR_ID, source, UserImportDraftSettings.blank(), 0);
		UserImportDraftMappingPreview mapping = new UserImportDraftMappingPreviewer()
				.preview(source, draft.settings());

		UserImportDraftResponse response = new UserImportDraftResponseFactory()
				.create(new UserImportDraftView(draft, mapping));

		assertThat(response.columns())
				.extracting(UserImportDraftResponse.Column::header, UserImportDraftResponse.Column::token)
				.containsExactly(
						tuple("{Name}", "#{1}"),
						tuple("Left{brace", "#{2}"),
						tuple("Right}brace", "#{3}"),
						tuple("Plain", "{Plain}"));
		assertTokenRenders(source, "#{1}", "wrapped");
		assertTokenRenders(source, "#{2}", "left");
		assertTokenRenders(source, "#{3}", "right");
		assertTokenRenders(source, "{Plain}", "plain");
	}

	@Test
	void emitsNamedTokenWhenHeaderMakesTokenExactlyOneThousandCodeUnits() {
		String header = "A".repeat(998);
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.HEADER, List.of(header), 1, List.of(row(2, "exact limit")));
		StoredUserImportDraft draft = new StoredUserImportDraft(
				DRAFT_ID, ACTOR_ID, source, UserImportDraftSettings.blank(), 0);
		UserImportDraftMappingPreview mapping = new UserImportDraftMappingPreviewer()
				.preview(source, draft.settings());

		UserImportDraftResponse response = new UserImportDraftResponseFactory()
				.create(new UserImportDraftView(draft, mapping));
		String emittedToken = response.columns().getFirst().token();

		assertThat(header).hasSize(998);
		assertThat(emittedToken).isEqualTo('{' + header + '}').hasSize(1_000);
		assertTokenRenders(source, emittedToken, "exact limit");
	}

	@Test
	void emitsPositionalTokenWhenNamedTokenWouldExceedOneThousandCodeUnits() {
		String header = "B".repeat(999);
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.HEADER, List.of(header), 1, List.of(row(2, "over limit")));
		StoredUserImportDraft draft = new StoredUserImportDraft(
				DRAFT_ID, ACTOR_ID, source, UserImportDraftSettings.blank(), 0);
		UserImportDraftMappingPreview mapping = new UserImportDraftMappingPreviewer()
				.preview(source, draft.settings());

		UserImportDraftResponse response = new UserImportDraftResponseFactory()
				.create(new UserImportDraftView(draft, mapping));
		String emittedToken = response.columns().getFirst().token();

		assertThat(header).hasSize(999);
		assertThat(emittedToken).isEqualTo("#{1}");
		assertTokenRenders(source, emittedToken, "over limit");
	}

	@Test
	void responseCollectionsAreDeeplyImmutableAndDetachedFromInputs() {
		ArrayList<String> columnSamples = new ArrayList<>(List.of("Ada"));
		ArrayList<UserImportDraftResponse.Column> columns = new ArrayList<>(List.of(
				new UserImportDraftResponse.Column(1, "Name", "{Name}", columnSamples)));
		java.util.EnumMap<UserImportField, List<String>> samples = new java.util.EnumMap<>(UserImportField.class);
		samples.put(UserImportField.FULL_NAME, new ArrayList<>(List.of("Ada")));
		ArrayList<UserImportDraftResponse.MappingError> errors = new ArrayList<>();
		Set<UserImportField> clearedMappings = java.util.EnumSet.of(UserImportField.EMAIL);
		UserImportDraftResponse response = new UserImportDraftResponse(
				DRAFT_ID, "\"draft:00000000-0000-0000-0000-000000000011:0\"", FirstRow.HEADER, 1,
				columns, UserImportDraftSettings.blank(), samples, errors, clearedMappings);

		clearedMappings.clear();
		columnSamples.clear();
		columns.clear();
		samples.get(UserImportField.FULL_NAME).clear();
		samples.clear();
		errors.add(new UserImportDraftResponse.MappingError(
				UserImportIssueCode.MISSING_MAPPING, UserImportIssuePhase.MAPPING, null,
				UserImportField.EMAIL, null, null, "Required import mapping is missing"));

		assertThat(response.columns()).singleElement().satisfies(column ->
				assertThat(column.samples()).containsExactly("Ada"));
		assertThat(response.mappingSamples()).containsEntry(UserImportField.FULL_NAME, List.of("Ada"));
		assertThat(response.mappingErrors()).isEmpty();
		assertThat(response.clearedMappings()).containsExactly(UserImportField.EMAIL);
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> response.columns().clear());
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> response.columns().getFirst().samples().clear());
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> response.mappingSamples().put(UserImportField.EMAIL, List.of()));
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> response.mappingSamples().get(UserImportField.FULL_NAME).clear());
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> response.mappingErrors().clear());
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> response.clearedMappings().clear());
	}

	private static CsvImportRow row(long recordNumber, String... values) {
		return new CsvImportRow(recordNumber, List.of(values));
	}

	private static void assertTokenRenders(ParsedImportSource source, String token, String expected) {
		List<UserImportIssue> issues = new ArrayList<>();
		CompiledImportTemplate compiled = new ImportTemplateCompiler()
				.compileField(token, UserImportField.FULL_NAME, source, issues);

		assertThat(issues).isEmpty();
		assertThat(ImportRowProcessor.renderField(compiled, source.rows().getFirst(), UserImportField.FULL_NAME))
				.isEqualTo(new TemplateRenderResult.Rendered(expected));
	}
}
