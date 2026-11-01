package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserImportPreviewResponseFactoryTests {

	private static final UUID PREVIEW_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000022");
	private static final UUID EXISTING_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000033");
	private static final UserImportPreviewSettings SETTINGS = new UserImportPreviewSettings(
			FirstRow.HEADER,
			new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, "Admin"),
			ExistingEmailStrategy.REPLACE);

	@Test
	void projectsEveryPublicFieldAndDerivesDeterministicSummaryCounts() {
		UserImportRowResult create = new UserImportRowResult(2, UserImportRowAction.CREATE, null,
				new UserImportRowValues("Ada Lovelace", "ada@example.com", null, "Platform", "Engineer", null, true),
				List.of(), List.of());
		UserImportRowResult replace = new UserImportRowResult(3, UserImportRowAction.REPLACE, EXISTING_USER_ID,
				new UserImportRowValues("Grace Hopper", "grace@example.com", "ada@example.com", "Platform",
						"Principal Engineer", "Navy", false),
				List.of(UserImportOverwriteField.FULL_NAME, UserImportOverwriteField.JOB_ROLE), List.of());
		UserImportRowResult skip = new UserImportRowResult(4, UserImportRowAction.SKIP, EXISTING_USER_ID,
				new UserImportRowValues("Retained", "retained@example.com", null, "Core", "Engineer", null, false),
				List.of(), List.of());
		UserImportRowResult invalid = new UserImportRowResult(5, UserImportRowAction.INVALID, null,
				new UserImportRowValues(null, "broken", null, null, null, null, null),
				List.of(), List.of(UserImportIssueCode.REQUIRED_VALUE, UserImportIssueCode.INVALID_EMAIL));
		UserImportIssue namedIssue = new UserImportIssue(UserImportIssueCode.REQUIRED_VALUE,
				UserImportIssuePhase.ROW, 5L, UserImportField.FULL_NAME, "Name", null,
				UserImportIssueCode.REQUIRED_VALUE.message());
		UserImportIssue positionalIssue = new UserImportIssue(UserImportIssueCode.COLUMN_OUT_OF_RANGE,
				UserImportIssuePhase.MAPPING, null, UserImportField.EMAIL, null, 7,
				UserImportIssueCode.COLUMN_OUT_OF_RANGE.message());
		StoredUserImportPreview stored = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				source(4), 41L, List.of(create, replace, skip, invalid), List.of(positionalIssue, namedIssue),
				List.of(team("platform"), team("core")), List.of(jobRole("engineer")),
				Optional.of(emptyProposal()));

		UserImportPreviewResponse response = new UserImportPreviewResponseFactory()
				.create(new UserImportPreviewView(stored, 41L));

		assertThat(response.id()).isEqualTo(PREVIEW_ID);
		assertThat(response.etag()).startsWith("\"").endsWith("\"").doesNotContain("=");
		assertThat(response.firstRow()).isEqualTo(FirstRow.HEADER);
		assertThat(response.existingEmailStrategy()).isEqualTo(ExistingEmailStrategy.REPLACE);
		assertThat(response.mappings()).isEqualTo(SETTINGS.mappings());
		assertThat(response.mappings().fixedIsAdmin()).isNull();
		assertThat(response.capturedOrganisationRevision()).isEqualTo(41L);
		assertThat(response.currentOrganisationRevision()).isEqualTo(41L);
		assertThat(response.valid()).isTrue();
		assertThat(response.stale()).isFalse();
		assertThat(response.confirmable()).isTrue();
		assertThat(response.revalidatable()).isTrue();
		assertThat(response.rows()).containsExactly(
				new UserImportPreviewResponse.Row(2, UserImportRowAction.CREATE, null,
						new UserImportPreviewResponse.Values("Ada Lovelace", "ada@example.com", null,
								"Platform", "Engineer", null, true), List.of(), List.of()),
				new UserImportPreviewResponse.Row(3, UserImportRowAction.REPLACE, EXISTING_USER_ID,
						new UserImportPreviewResponse.Values("Grace Hopper", "grace@example.com", "ada@example.com",
								"Platform", "Principal Engineer", "Navy", false),
						List.of(UserImportOverwriteField.FULL_NAME, UserImportOverwriteField.JOB_ROLE), List.of()),
				new UserImportPreviewResponse.Row(4, UserImportRowAction.SKIP, EXISTING_USER_ID,
						new UserImportPreviewResponse.Values("Retained", "retained@example.com", null,
								"Core", "Engineer", null, false), List.of(), List.of()),
				new UserImportPreviewResponse.Row(5, UserImportRowAction.INVALID, null,
						new UserImportPreviewResponse.Values(null, "broken", null, null, null, null, null),
						List.of(), List.of(UserImportIssueCode.REQUIRED_VALUE, UserImportIssueCode.INVALID_EMAIL)));
		assertThat(response.errors()).containsExactly(
				new UserImportPreviewResponse.Error(UserImportIssueCode.COLUMN_OUT_OF_RANGE,
						UserImportIssuePhase.MAPPING, null, UserImportField.EMAIL, null, 7,
						UserImportIssueCode.COLUMN_OUT_OF_RANGE.message()),
				new UserImportPreviewResponse.Error(UserImportIssueCode.REQUIRED_VALUE,
						UserImportIssuePhase.ROW, 5L, UserImportField.FULL_NAME, "Name", null,
						UserImportIssueCode.REQUIRED_VALUE.message()));
		assertThat(response.summary()).isEqualTo(new UserImportPreviewResponse.Summary(
				4, 1, 1, 1, 1, 2, 1, 2, 1));
	}

	@Test
	void structuralRejectionHasNullRevisionsAndTheNonValidNonRevalidatableTruthTable() {
		UserImportIssue issue = new UserImportIssue(UserImportIssueCode.EMPTY_FILE,
				UserImportIssuePhase.FILE, null, null, null, UserImportIssueCode.EMPTY_FILE.message());
		StoredUserImportPreview stored = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				null, null, List.of(), List.of(issue), List.of(), List.of(), Optional.empty());

		UserImportPreviewResponse response = new UserImportPreviewResponseFactory()
				.create(new UserImportPreviewView(stored, null));

		assertThat(response.capturedOrganisationRevision()).isNull();
		assertThat(response.currentOrganisationRevision()).isNull();
		assertThat(response.valid()).isFalse();
		assertThat(response.stale()).isFalse();
		assertThat(response.confirmable()).isFalse();
		assertThat(response.revalidatable()).isFalse();
		assertThat(response.summary()).isEqualTo(new UserImportPreviewResponse.Summary(
				0, 0, 0, 0, 0, 1, 0, 0, 0));
	}

	@Test
	void equalViewsHaveStableStrongEtagsAndARevisionChangeChangesTheRepresentationValidator() {
		StoredUserImportPreview stored = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				source(0), 41L, List.of(), List.of(), List.of(), List.of(), Optional.of(emptyProposal()));
		UserImportPreviewResponseFactory factory = new UserImportPreviewResponseFactory();

		UserImportPreviewResponse current = factory.create(new UserImportPreviewView(stored, 41L));
		UserImportPreviewResponse equal = factory.create(new UserImportPreviewView(stored, 41L));
		UserImportPreviewResponse stale = factory.create(new UserImportPreviewView(stored, 42L));

		assertThat(equal.etag()).isEqualTo(current.etag());
		assertThat(stale.etag()).isNotEqualTo(current.etag());
		assertThat(stale.valid()).isTrue();
		assertThat(stale.stale()).isTrue();
		assertThat(stale.confirmable()).isFalse();
		assertThat(stale.revalidatable()).isTrue();
	}

	@Test
	void confirmedNoOpPreviewIsNotConfirmableAndHasANewEtag() {
		StoredUserImportPreview unconfirmed = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				source(0), 41L, List.of(), List.of(), List.of(), List.of(), Optional.of(emptyProposal()), false);
		StoredUserImportPreview confirmed = unconfirmed.withConfirmed();
		UserImportPreviewResponseFactory factory = new UserImportPreviewResponseFactory();

		UserImportPreviewResponse unconfirmedResponse = factory.create(new UserImportPreviewView(unconfirmed, 41L));
		UserImportPreviewResponse confirmedResponse = factory.create(new UserImportPreviewView(confirmed, 41L));

		assertThat(unconfirmedResponse.confirmed()).isFalse();
		assertThat(unconfirmedResponse.confirmable()).isTrue();
		assertThat(confirmedResponse.confirmed()).isTrue();
		assertThat(confirmedResponse.confirmable()).isFalse();
		assertThat(confirmedResponse.etag()).isNotEqualTo(unconfirmedResponse.etag());
		assertThat(confirmed).usingRecursiveComparison()
				.ignoringFields("confirmed")
				.isEqualTo(unconfirmed);
		assertThat(confirmed.rows()).isEqualTo(unconfirmed.rows());
		assertThat(confirmed.issues()).isEqualTo(unconfirmed.issues());
		assertThat(confirmed.proposal()).isEqualTo(unconfirmed.proposal());
		assertThat(confirmed.capturedOrganisationRevision()).isEqualTo(unconfirmed.capturedOrganisationRevision());
	}

	private static ParsedImportSource source(int rows) {
		return new ParsedImportSource(FirstRow.HEADER, List.of("Name"), 1,
				java.util.stream.LongStream.range(0, rows)
						.mapToObj(index -> new CsvImportRow(index + 2, List.of("Name " + index)))
						.toList());
	}

	private static ProposedTeam team(String key) {
		return new ProposedTeam(new TeamImportReference.Proposed(key), key, "#000000", 2);
	}

	private static ProposedJobRole jobRole(String key) {
		return new ProposedJobRole(new JobRoleImportReference.Proposed(key), key, 2);
	}

	private static UserImportProposal emptyProposal() {
		return new UserImportProposal(new ProposedOrganisation(List.of()), List.of(), List.of(), List.of(), List.of());
	}
}
