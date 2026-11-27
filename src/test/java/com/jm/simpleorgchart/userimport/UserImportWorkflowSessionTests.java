package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserImportWorkflowSessionTests {

	private static final UUID ACTOR = id(1);
	private static final UUID OTHER_ACTOR = id(2);

	private static final ParsedImportSource SOURCE = new ParsedImportSource(
			FirstRow.DATA, List.of(), 1, List.of(new CsvImportRow(1, List.of("Ada"))));

	private final UserImportWorkflowSession session = new UserImportWorkflowSession();

	@Test
	void blankDraftSettingsStartWithNoMappingsAndTheErrorStrategy() {
		UserImportDraftSettings settings = UserImportDraftSettings.blank();

		assertThat(settings.mappings()).isEqualTo(
				new UserImportMappings(null, null, null, null, null, null, null, null));
		assertThat(settings.existingEmailStrategy()).isEqualTo(ExistingEmailStrategy.ERROR);
	}

	@Test
	void draftSettingsRejectMissingValues() {
		assertThatThrownBy(() -> new UserImportDraftSettings(null, ExistingEmailStrategy.ERROR))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Import mappings are required");
		assertThatThrownBy(() -> new UserImportDraftSettings(
				UserImportDraftSettings.blank().mappings(), null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Existing email strategy is required");
	}

	@Test
	void draftRejectsMissingImmutableValues() {
		UserImportDraftSettings settings = UserImportDraftSettings.blank();

		assertThatThrownBy(() -> new StoredUserImportDraft(null, ACTOR, SOURCE, settings, 0))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Draft ID is required");
		assertThatThrownBy(() -> new StoredUserImportDraft(id(10), null, SOURCE, settings, 0))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Actor ID is required");
		assertThatThrownBy(() -> new StoredUserImportDraft(id(10), ACTOR, null, settings, 0))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Parsed source is required");
		assertThatThrownBy(() -> new StoredUserImportDraft(id(10), ACTOR, SOURCE, null, 0))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Draft settings are required");
	}

	@Test
	void draftRetainsItsImmutableValuesAndRejectsNegativeVersions() {
		UserImportDraftSettings settings = UserImportDraftSettings.blank();
		StoredUserImportDraft initial = new StoredUserImportDraft(id(10), ACTOR, SOURCE, settings, 0);
		StoredUserImportDraft edited = new StoredUserImportDraft(id(10), ACTOR, SOURCE, settings, 3);

		assertThat(initial.id()).isEqualTo(id(10));
		assertThat(initial.actorId()).isEqualTo(ACTOR);
		assertThat(initial.source()).isSameAs(SOURCE);
		assertThat(initial.settings()).isSameAs(settings);
		assertThat(initial.version()).isZero();
		assertThat(edited.version()).isEqualTo(3);
		assertThatThrownBy(() -> new StoredUserImportDraft(id(10), ACTOR, SOURCE, settings, -1))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Draft version must not be negative");
	}

	@Test
	void workflowContractIsSealedToDraftsAndPreviews() {
		assertThat(StoredUserImportWorkflow.class.isSealed()).isTrue();
		assertThat(StoredUserImportWorkflow.class.getPermittedSubclasses())
				.containsExactlyInAnyOrder(StoredUserImportDraft.class, StoredUserImportPreview.class);
		assertThat(draft(id(10), ACTOR)).isInstanceOf(StoredUserImportWorkflow.class);
		assertThat(preview(id(11), ACTOR)).isInstanceOf(StoredUserImportWorkflow.class);
	}

	@Test
	void actorMismatchMakesTheCurrentWorkflowAbsentForDraftsAndPreviews() {
		StoredUserImportDraft draft = draft(id(10), ACTOR);
		StoredUserImportPreview preview = preview(id(11), ACTOR);

		session.replace(draft);

		assertThat(session.current(ACTOR)).containsSame(draft);
		assertThat(session.current(OTHER_ACTOR)).isEmpty();

		session.replace(preview);

		assertThat(session.current(ACTOR)).containsSame(preview);
		assertThat(session.current(OTHER_ACTOR)).isEmpty();
	}

	@Test
	void replacementMakesOnlyTheNewWorkflowCurrent() {
		StoredUserImportDraft first = draft(id(10), ACTOR);
		StoredUserImportPreview second = preview(id(12), ACTOR);

		session.replace(first);
		session.replace(second);

		assertThat(session.current(ACTOR)).containsSame(second);
		assertThat(session.current(ACTOR).orElseThrow()).isNotSameAs(first);
	}

	@Test
	void compareAndReplaceSucceedsAcrossWorkflowTypesAndCannotOverwriteANewerWorkflow() {
		StoredUserImportDraft original = draft(id(11), ACTOR);
		StoredUserImportPreview replacement = preview(id(12), ACTOR);
		StoredUserImportDraft staleReplacement = draft(id(13), ACTOR);
		session.replace(original);

		assertThat(session.replaceIfCurrent(ACTOR, original.id(), replacement)).isTrue();
		assertThat(session.replaceIfCurrent(ACTOR, original.id(), staleReplacement)).isFalse();
		assertThatThrownBy(() -> session.replaceIfCurrent(OTHER_ACTOR, replacement.id(), staleReplacement))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Replacement workflow must belong to the current actor");
		assertThat(session.current(ACTOR)).containsSame(replacement);
	}

	@Test
	void compareAndReplaceRejectsAReplacementOwnedByAnotherActor() {
		StoredUserImportDraft original = draft(id(11), ACTOR);
		StoredUserImportPreview foreignReplacement = preview(id(12), OTHER_ACTOR);
		session.replace(original);

		assertThatThrownBy(() -> session.replaceIfCurrent(ACTOR, original.id(), foreignReplacement))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Replacement workflow must belong to the current actor");
		assertThat(session.current(ACTOR)).containsSame(original);
	}

	@Test
	void draftCompareAndReplaceAllowsOnlyOneUpdateFromTheSameIdAndVersion() {
		StoredUserImportDraft original = draft(id(11), ACTOR, 0);
		StoredUserImportDraft firstReplacement = draft(id(11), ACTOR, 1);
		StoredUserImportDraft staleReplacement = draft(id(11), ACTOR, 1);
		session.replace(original);

		assertThat(session.replaceDraftIfCurrent(
				ACTOR, original.id(), original.version(), firstReplacement)).isTrue();
		assertThat(session.replaceDraftIfCurrent(
				ACTOR, original.id(), original.version(), staleReplacement)).isFalse();
		assertThat(session.current(ACTOR)).containsSame(firstReplacement);
	}

	@Test
	void previewReplacementMarksOnlyTheExactActorPreviewConfirmed() {
		StoredUserImportPreview preview = preview(id(11), ACTOR);
		StoredUserImportPreview confirmed = preview.withConfirmed();
		session.replace(preview);

		assertThat(session.replacePreviewIfCurrent(
				OTHER_ACTOR, preview, preview(id(11), OTHER_ACTOR).withConfirmed())).isFalse();
		assertThat(session.replacePreviewIfCurrent(ACTOR, preview(id(12), ACTOR), confirmed)).isFalse();
		assertThat(session.current(ACTOR)).containsSame(preview);
		assertThat(session.replacePreviewIfCurrent(ACTOR, preview, confirmed)).isTrue();

		assertThat(session.current(ACTOR)).containsSame(confirmed);
		assertThat(preview.confirmed()).isFalse();
		assertThat(session.replacePreviewIfCurrent(ACTOR, preview, preview.withConfirmed())).isFalse();
	}

	@Test
	void previewReplacementDoesNotOverwriteANewerPreview() {
		StoredUserImportPreview original = preview(id(11), ACTOR);
		StoredUserImportPreview newer = preview(id(12), ACTOR);
		session.replace(original);
		session.replace(newer);

		assertThat(session.replacePreviewIfCurrent(ACTOR, original, original.withConfirmed())).isFalse();
		assertThat(session.current(ACTOR)).containsSame(newer);
		assertThat(newer.confirmed()).isFalse();
	}

	@Test
	void previewReplacementCannotReplaceADraft() {
		StoredUserImportDraft draft = draft(id(11), ACTOR);
		StoredUserImportPreview preview = preview(id(11), ACTOR);
		session.replace(draft);

		assertThat(session.replacePreviewIfCurrent(ACTOR, preview, preview.withConfirmed())).isFalse();
		assertThat(session.current(ACTOR)).containsSame(draft);
	}

	private static StoredUserImportDraft draft(UUID draftId, UUID actorId) {
		return draft(draftId, actorId, 0);
	}

	private static StoredUserImportDraft draft(UUID draftId, UUID actorId, long version) {
		return new StoredUserImportDraft(
				draftId, actorId, SOURCE, UserImportDraftSettings.blank(), version);
	}

	private static StoredUserImportPreview preview(UUID previewId, UUID actorId) {
		return new StoredUserImportPreview(previewId, actorId, settings(), null, null,
				List.of(), List.of(), List.of(), List.of(),
				0, Optional.empty(), false);
	}

	private static UserImportPreviewSettings settings() {
		return new UserImportPreviewSettings(FirstRow.HEADER,
				new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, null),
				ExistingEmailStrategy.ERROR);
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}
}
