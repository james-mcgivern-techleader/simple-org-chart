package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserImportPreviewDraftServiceTests {

	private static final UUID ACTOR = new UUID(0, 1);
	private static final UUID OTHER_ACTOR = new UUID(0, 2);
	private static final UserImportPreviewSettings SETTINGS = new UserImportPreviewSettings(
			FirstRow.HEADER,
			new UserImportMappings("Person: {Name}", "{Email}", "{Role}", null, null, null, null, false),
			ExistingEmailStrategy.SKIP);
	private static final ParsedImportSource SOURCE = new ParsedImportSource(
			FirstRow.HEADER,
			List.of("Name", "Email", "Role"),
			3,
			List.of(new CsvImportRow(2, List.of("Ada", "ada@example.com", "Engineer"))));

	private final UserImportWorkflowSession session = new UserImportWorkflowSession();
	private final FixedSnapshotReader snapshotReader = new FixedSnapshotReader();
	private final UserImportPreviewDraftService service = new UserImportPreviewDraftService(
			session, snapshotReader, new UserImportDraftMappingPreviewer());

	@Test
	void validInvalidAndStalePreviewsReturnToFreshDraftsWithRetainedSourceAndSettings() {
		for (PreviewCase previewCase : List.of(
				new PreviewCase(Optional.of(proposal()), 7, 7),
				new PreviewCase(Optional.empty(), 7, 7),
				new PreviewCase(Optional.of(proposal()), 7, 8))) {
			StoredUserImportPreview preview = preview(previewCase.proposal(), false, SOURCE, (long) previewCase.captured());
			session.replace(preview);
			snapshotReader.revision = previewCase.current();
			String etag = UserImportPreviewEtag.from(new UserImportPreviewView(preview, (long) previewCase.current()));

			UserImportDraftView result = service.resume(ACTOR, preview.id(), UserImportStrongEtag.parse(etag));

			assertThat(result.draft().id()).isNotEqualTo(preview.id());
			assertThat(result.draft().actorId()).isEqualTo(ACTOR);
			assertThat(result.draft().source()).isSameAs(SOURCE);
			assertThat(result.draft().settings()).isEqualTo(
					new UserImportDraftSettings(SETTINGS.mappings(), ExistingEmailStrategy.SKIP));
			assertThat(result.draft().version()).isZero();
			assertThat(result.mappingPreview().samples().get(UserImportField.FULL_NAME))
					.containsExactly("Person: Ada");
			assertThat(result.clearedMappings()).isEmpty();
			assertThat(session.current(ACTOR)).containsSame(result.draft());
			assertThatThrownBy(() -> service.resume(ACTOR, preview.id(), UserImportStrongEtag.parse(etag)))
					.isInstanceOf(UserImportPreviewNotFoundException.class);
		}
	}

	@Test
	void structuralPreviewWithoutRetainedSourceCannotReturnToMapAndRemainsCurrent() {
		StoredUserImportPreview preview = preview(Optional.empty(), false, null, null);
		session.replace(preview);

		assertThatThrownBy(() -> service.resume(
				ACTOR, preview.id(), UserImportStrongEtag.parse(etag(preview, null))))
				.isInstanceOf(UserImportPreviewNotRevalidatableException.class);
		assertThat(session.current(ACTOR)).containsSame(preview);
	}

	@Test
	void confirmedPreviewCannotReturnToMapAndRemainsCurrent() {
		StoredUserImportPreview preview = preview(Optional.of(proposal()), true, SOURCE, 7L);
		session.replace(preview);

		assertThatThrownBy(() -> service.resume(
				ACTOR, preview.id(), UserImportStrongEtag.parse(etag(preview, 7L))))
				.isInstanceOf(UserImportAlreadyConfirmedException.class);
		assertThat(session.current(ACTOR)).containsSame(preview);
	}

	@Test
	void actorMismatchAndNonCurrentPreviewIdsAreNotDisclosedOrReplaced() {
		StoredUserImportPreview preview = preview(Optional.of(proposal()), false, SOURCE, 7L);
		session.replace(preview);
		UserImportStrongEtag ifMatch = UserImportStrongEtag.parse(etag(preview, 7L));

		assertThatThrownBy(() -> service.resume(OTHER_ACTOR, preview.id(), ifMatch))
				.isInstanceOf(UserImportPreviewNotFoundException.class);
		assertThatThrownBy(() -> service.resume(ACTOR, new UUID(0, 99), ifMatch))
				.isInstanceOf(UserImportPreviewNotFoundException.class);
		assertThat(session.current(ACTOR)).containsSame(preview);
	}

	@Test
	void staleEtagCannotReplaceThePreview() {
		StoredUserImportPreview preview = preview(Optional.of(proposal()), false, SOURCE, 7L);
		session.replace(preview);
		snapshotReader.revision = 8;

		assertThatThrownBy(() -> service.resume(
				ACTOR, preview.id(), UserImportStrongEtag.parse(etag(preview, 7L))))
				.isInstanceOf(UserImportConfirmationPreconditionException.class);
		assertThat(session.current(ACTOR)).containsSame(preview);
	}

	private static String etag(StoredUserImportPreview preview, Long currentRevision) {
		return UserImportPreviewEtag.from(new UserImportPreviewView(preview, currentRevision));
	}

	private static StoredUserImportPreview preview(
			Optional<UserImportProposal> proposal,
			boolean confirmed,
			ParsedImportSource source,
			Long capturedRevision) {
		return new StoredUserImportPreview(
				UUID.randomUUID(), ACTOR, SETTINGS, source, capturedRevision,
				List.of(), List.of(), List.of(), List.of(), 0, proposal, confirmed);
	}

	private static UserImportProposal proposal() {
		return new UserImportProposal(
				new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of());
	}

	private record PreviewCase(Optional<UserImportProposal> proposal, int captured, int current) {
	}

	private static final class FixedSnapshotReader extends UserImportSnapshotReader {

		private long revision = 7;

		private FixedSnapshotReader() {
			super(null, null, null, null, null);
		}

		@Override
		public long currentRevision() {
			return revision;
		}
	}
}
