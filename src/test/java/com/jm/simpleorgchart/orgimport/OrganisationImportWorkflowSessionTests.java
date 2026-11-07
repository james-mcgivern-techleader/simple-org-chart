package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class OrganisationImportWorkflowSessionTests {
	@Test void isolatesActorsAndRejectsLateReplacement() {
		var session = new OrganisationImportWorkflowSession();
		var actor = UUID.randomUUID();
		var draft = OrganisationImportDraftServiceTests.draft(actor);
		session.replace(draft);
		assertThat(session.current(UUID.randomUUID())).isEmpty();
		var newer = new StoredOrganisationImportDraft(draft.id(), actor, draft.document(), draft.existingEmailStrategy(),
				draft.snapshot(), draft.issues(), draft.teamColourConflicts(), Map.of(), 1);
		assertThat(session.replaceDraftIfCurrent(actor, draft.id(), 0, newer)).isTrue();
		assertThat(session.replaceDraftIfCurrent(actor, draft.id(), 0, draft)).isFalse();
		assertThat(session.current(actor)).contains(newer);
		assertThatThrownBy(() -> session.replaceDraftIfCurrent(actor, draft.id(), 1,
				OrganisationImportPreviewServiceTests.stored(UUID.randomUUID(), UUID.randomUUID())))
				.isInstanceOf(IllegalArgumentException.class);
		var preview = OrganisationImportPreviewServiceTests.stored(UUID.randomUUID(), actor);
		assertThat(session.replaceDraftIfCurrent(actor, draft.id(), 1, preview)).isTrue();
		assertThat(session.current(actor)).contains(preview);
		assertThat(session.replaceDraftIfCurrent(actor, draft.id(), 1, newer)).isFalse();
	}

	@Test void copiesMutableListsAndDecisionMaps() {
		var draft = OrganisationImportDraftServiceTests.draft(UUID.randomUUID());
		var issues = new ArrayList<>(draft.issues());
		var conflicts = new ArrayList<>(draft.teamColourConflicts());
		var decisions = new HashMap<String, TeamColourDecision>();
		decisions.put("engineering", OrganisationImportDraftServiceTests.decision());
		var copy = new StoredOrganisationImportDraft(draft.id(), draft.actorId(), draft.document(),
				draft.existingEmailStrategy(), draft.snapshot(), issues, conflicts, decisions, 0);
		issues.clear(); conflicts.clear(); decisions.clear();
		assertThat(copy.teamColourConflicts()).hasSize(1);
		assertThat(copy.teamColourDecisions()).hasSize(1);
		assertThatThrownBy(() -> copy.teamColourDecisions().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> copy.teamColourConflicts().clear()).isInstanceOf(UnsupportedOperationException.class);
	}
}
