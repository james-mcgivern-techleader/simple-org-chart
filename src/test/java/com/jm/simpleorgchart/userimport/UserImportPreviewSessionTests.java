package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserImportPreviewSessionTests {

	private static final UUID ACTOR = id(1);
	private static final UUID OTHER_ACTOR = id(2);

	private final UserImportPreviewSession session = new UserImportPreviewSession();

	@Test
	void actorMismatchMakesTheCurrentPreviewAbsent() {
		StoredUserImportPreview preview = preview(id(11), ACTOR);

		session.replace(preview);

		assertThat(session.current(ACTOR)).containsSame(preview);
		assertThat(session.current(OTHER_ACTOR)).isEmpty();
	}

	@Test
	void replacementMakesOnlyTheNewPreviewCurrent() {
		StoredUserImportPreview first = preview(id(11), ACTOR);
		StoredUserImportPreview second = preview(id(12), ACTOR);

		session.replace(first);
		session.replace(second);

		assertThat(session.current(ACTOR)).containsSame(second);
		assertThat(session.current(ACTOR).orElseThrow()).isNotSameAs(first);
	}

	@Test
	void compareAndReplaceSucceedsOnceAndCannotOverwriteANewerPreview() {
		StoredUserImportPreview original = preview(id(11), ACTOR);
		StoredUserImportPreview replacement = preview(id(12), ACTOR);
		StoredUserImportPreview staleReplacement = preview(id(13), ACTOR);
		session.replace(original);

		assertThat(session.replaceIfCurrent(ACTOR, original.id(), replacement)).isTrue();
		assertThat(session.replaceIfCurrent(ACTOR, original.id(), staleReplacement)).isFalse();
		assertThat(session.replaceIfCurrent(OTHER_ACTOR, replacement.id(), staleReplacement)).isFalse();
		assertThat(session.current(ACTOR)).containsSame(replacement);
	}

	@Test
	void confirmIfCurrentMarksOnlyTheExpectedActorPreviewConfirmed() {
		StoredUserImportPreview preview = preview(id(11), ACTOR);
		session.replace(preview);

		assertThat(session.confirmIfCurrent(OTHER_ACTOR, preview.id())).isFalse();
		assertThat(session.confirmIfCurrent(ACTOR, id(12))).isFalse();
		assertThat(session.current(ACTOR)).containsSame(preview);
		assertThat(session.confirmIfCurrent(ACTOR, preview.id())).isTrue();

		StoredUserImportPreview confirmed = session.current(ACTOR).orElseThrow();
		assertThat(confirmed).isNotSameAs(preview);
		assertThat(confirmed.confirmed()).isTrue();
		assertThat(preview.confirmed()).isFalse();
		assertThat(session.confirmIfCurrent(ACTOR, preview.id())).isFalse();
	}

	@Test
	void confirmIfCurrentDoesNotOverwriteANewerPreview() {
		StoredUserImportPreview original = preview(id(11), ACTOR);
		StoredUserImportPreview newer = preview(id(12), ACTOR);
		session.replace(original);
		session.replace(newer);

		assertThat(session.confirmIfCurrent(ACTOR, original.id())).isFalse();
		assertThat(session.current(ACTOR)).containsSame(newer);
		assertThat(newer.confirmed()).isFalse();
	}

	private static StoredUserImportPreview preview(UUID previewId, UUID actorId) {
		return new StoredUserImportPreview(previewId, actorId, settings(), null, null,
				List.of(), List.of(), List.of(), List.of(), Optional.empty(), false);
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
