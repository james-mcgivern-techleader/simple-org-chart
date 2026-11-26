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
		UserImportRowResult noChangeReplacement = new UserImportRowResult(4, UserImportRowAction.REPLACE,
				EXISTING_USER_ID,
				new UserImportRowValues("Unchanged", "unchanged@example.com", null, "Core", "Engineer", null, false),
				List.of(), List.of());
		UserImportRowResult skip = new UserImportRowResult(5, UserImportRowAction.SKIP, EXISTING_USER_ID,
				new UserImportRowValues("Retained", "retained@example.com", null, "Core", "Engineer", null, false),
				List.of(), List.of());
		UserImportRowResult invalid = new UserImportRowResult(6, UserImportRowAction.INVALID, null,
				new UserImportRowValues(null, "broken", null, null, null, null, null),
				List.of(), List.of(UserImportIssueCode.REQUIRED_VALUE, UserImportIssueCode.INVALID_EMAIL));
		UserImportIssue namedIssue = new UserImportIssue(UserImportIssueCode.REQUIRED_VALUE,
				UserImportIssuePhase.ROW, 6L, UserImportField.FULL_NAME, "Name", null,
				UserImportIssueCode.REQUIRED_VALUE.message());
		UserImportIssue positionalIssue = new UserImportIssue(UserImportIssueCode.COLUMN_OUT_OF_RANGE,
				UserImportIssuePhase.MAPPING, null, UserImportField.EMAIL, null, 7,
				UserImportIssueCode.COLUMN_OUT_OF_RANGE.message());
		StoredUserImportPreview stored = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				source(5), 41L, List.of(create, replace, noChangeReplacement, skip, invalid),
				List.of(positionalIssue, namedIssue),
				List.of(new UserImportTeamReview("Platform", "#ffffff", 2),
						new UserImportTeamReview("Core", "#ffffff", 1)),
				List.of(new UserImportJobRoleReview("Engineer", 3)),
				2, Optional.of(emptyProposal()));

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
				new UserImportPreviewResponse.Row(4, UserImportRowAction.REPLACE, EXISTING_USER_ID,
						new UserImportPreviewResponse.Values("Unchanged", "unchanged@example.com", null,
								"Core", "Engineer", null, false), List.of(), List.of()),
				new UserImportPreviewResponse.Row(5, UserImportRowAction.SKIP, EXISTING_USER_ID,
						new UserImportPreviewResponse.Values("Retained", "retained@example.com", null,
								"Core", "Engineer", null, false), List.of(), List.of()),
				new UserImportPreviewResponse.Row(6, UserImportRowAction.INVALID, null,
						new UserImportPreviewResponse.Values(null, "broken", null, null, null, null, null),
						List.of(), List.of(UserImportIssueCode.REQUIRED_VALUE, UserImportIssueCode.INVALID_EMAIL)));
		assertThat(response.errors()).containsExactly(
				new UserImportPreviewResponse.Error(UserImportIssueCode.COLUMN_OUT_OF_RANGE,
						UserImportIssuePhase.MAPPING, null, UserImportField.EMAIL, null, 7,
						UserImportIssueCode.COLUMN_OUT_OF_RANGE.message()),
				new UserImportPreviewResponse.Error(UserImportIssueCode.REQUIRED_VALUE,
						UserImportIssuePhase.ROW, 6L, UserImportField.FULL_NAME, "Name", null,
						UserImportIssueCode.REQUIRED_VALUE.message()));
		assertThat(response.newTeams()).containsExactly(
				new UserImportPreviewResponse.NewTeam("Platform", "#ffffff", 2),
				new UserImportPreviewResponse.NewTeam("Core", "#ffffff", 1));
		assertThat(response.newJobRoles()).containsExactly(
				new UserImportPreviewResponse.NewJobRole("Engineer", 3));
		assertThat(response.summary()).isEqualTo(new UserImportPreviewResponse.Summary(
				5, 1, 2, 1, 1, 2, 1, 2, 1, 2));
	}

	@Test
	void structuralRejectionHasNullRevisionsAndTheNonValidNonRevalidatableTruthTable() {
		UserImportIssue issue = new UserImportIssue(UserImportIssueCode.EMPTY_FILE,
				UserImportIssuePhase.FILE, null, null, null, UserImportIssueCode.EMPTY_FILE.message());
		StoredUserImportPreview stored = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				null, null, List.of(), List.of(issue), List.of(), List.of(),
				0, Optional.empty());

		UserImportPreviewResponse response = new UserImportPreviewResponseFactory()
				.create(new UserImportPreviewView(stored, null));

		assertThat(response.capturedOrganisationRevision()).isNull();
		assertThat(response.currentOrganisationRevision()).isNull();
		assertThat(response.valid()).isFalse();
		assertThat(response.stale()).isFalse();
		assertThat(response.confirmable()).isFalse();
		assertThat(response.revalidatable()).isFalse();
		assertThat(response.summary()).isEqualTo(new UserImportPreviewResponse.Summary(
				0, 0, 0, 0, 0, 1, 0, 0, 0, 0));
	}

	@Test
	void equalViewsHaveStableStrongEtagsAndARevisionChangeChangesTheRepresentationValidator() {
		StoredUserImportPreview stored = new StoredUserImportPreview(PREVIEW_ID, ACTOR_ID, SETTINGS,
				source(0), 41L, List.of(), List.of(), List.of(), List.of(),
				0, Optional.of(emptyProposal()));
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
				source(0), 41L, List.of(), List.of(), List.of(), List.of(),
				0, Optional.of(emptyProposal()), false);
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

	private static UserImportProposal emptyProposal() {
		return new UserImportProposal(new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of());
	}
}
