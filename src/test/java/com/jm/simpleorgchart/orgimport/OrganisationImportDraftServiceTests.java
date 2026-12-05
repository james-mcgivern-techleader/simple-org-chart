package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class OrganisationImportDraftServiceTests {
	static final String JSON = """
{
  "orgVersion": 1,
  "teams": [
	{
	  "name": "Engineering",
	  "colour": "#4f46e5"
	}
  ],
  "jobRoles": [],
  "people": [],
  "positions": []
}
""";
	final UUID actor = UUID.randomUUID();
	final OrganisationImportWorkflowSession session = new OrganisationImportWorkflowSession();
	final OrganisationDataSnapshotReader reader = mock(OrganisationDataSnapshotReader.class);
	final OrganisationImportDraftService service = new OrganisationImportDraftService(session, reader);

	@Test void uploadCapturesSnapshotCreatesV7IdAndDisposesRawBytes() {
		when(reader.read()).thenReturn(snapshot());
		byte[] bytes = JSON.getBytes(StandardCharsets.UTF_8);
		var view = service.create(actor, bytes, OrganisationExistingEmailStrategy.ERROR);
		assertThat(view.draft().id().version()).isEqualTo(7);
		assertThat(view.draft().snapshot().organisationRevision()).isEqualTo(12);
		assertThat(bytes).containsOnly((byte) 0);
		assertThat(view.draft().document().teams().getFirst().name()).isEqualTo("Engineering");
		assertThat(view.resolutionsComplete()).isFalse();
		assertThat(service.currentWorkflow(actor)).contains(view.draft());
		assertThatThrownBy(() -> service.get(UUID.randomUUID(), view.draft().id()))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
	}

	@Test void fatalUploadPreservesPriorWorkflowWhileSemanticIssuesCreateDraft() {
		when(reader.read()).thenReturn(snapshot());
		var old = service.create(actor, JSON.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR);
		byte[] fatal = "{\"private-name@example.com\":1}".getBytes(StandardCharsets.UTF_8);
		assertThatThrownBy(() -> service.create(actor, fatal, OrganisationExistingEmailStrategy.ERROR))
				.isInstanceOf(OrganisationImportDraftService.InvalidDraftException.class);
		assertThat(fatal).containsOnly((byte) 0);
		assertThat(service.currentWorkflow(actor)).contains(old.draft());
		var invalid = service.create(actor, JSON.replace("Engineering", "").getBytes(StandardCharsets.UTF_8),
				OrganisationExistingEmailStrategy.ERROR);
		assertThat(invalid.draft().issues()).extracting(OrganisationImportIssue::code)
				.contains(OrganisationImportIssueCode.BLANK_VALUE);
		assertThat(service.currentWorkflow(actor)).contains(invalid.draft());
		assertThatThrownBy(() -> service.get(actor, old.draft().id())).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
	}

	@Test void savesExactDecisionsAndChangesEtagEvenWhenSavingSameSettings() {
		when(reader.read()).thenReturn(snapshot());
		var initial = service.create(actor, JSON.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR);
		String etag = OrganisationImportDraftEtag.from(initial.draft());
		var saved = service.updateResolutions(actor, initial.draft().id(), OrganisationImportDraftEtag.parse(etag),
				OrganisationExistingEmailStrategy.SKIP, List.of(decision()));
		assertThat(saved.resolutionsComplete()).isTrue();
		assertThat(saved.draft().teamColourDecisions()).containsEntry("engineering", decision());
		assertThat(saved.draft().existingEmailStrategy()).isEqualTo(OrganisationExistingEmailStrategy.SKIP);
		assertThat(OrganisationImportDraftEtag.from(saved.draft())).isNotEqualTo(etag);
		assertThatThrownBy(() -> service.updateResolutions(actor, initial.draft().id(), OrganisationImportDraftEtag.parse(etag),
				OrganisationExistingEmailStrategy.ERROR, List.of())).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		var again = service.updateResolutions(actor, saved.draft().id(),
				OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(saved.draft())),
				OrganisationExistingEmailStrategy.SKIP, List.of(decision()));
		assertThat(OrganisationImportDraftEtag.from(again.draft())).isNotEqualTo(OrganisationImportDraftEtag.from(saved.draft()));
	}

	@Test void everyValidConflictNeedsItsOwnChoiceEvenAlongsideInvalidEntries() {
		var teams = new ArrayList<>(snapshot().snapshot().teams());
		teams.add(new OrganisationDataSnapshot.TeamSnapshot(UUID.randomUUID(), "Operations", "#ffffff"));
		when(reader.read()).thenReturn(new RevisionedOrganisationDataSnapshot(12,
				OrganisationImportFixtures.snapshot(List.of(), teams, List.of())));
		String json = """
			{"orgVersion":1,"teams":[{"name":"Engineering","colour":"#4f46e5"},{"name":"Operations","colour":"#000000"},{}],"jobRoles":[],"positions":[],"people":[]}
			""";
		var initial = service.create(actor, json.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR);
		assertThat(initial.draft().issues()).isNotEmpty();
		assertThat(initial.draft().teamColourConflicts()).hasSize(2);
		var partial = service.updateResolutions(actor, initial.draft().id(),
				OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(initial.draft())),
				OrganisationExistingEmailStrategy.ERROR, List.of(decision()));
		assertThat(partial.resolutionsComplete()).isFalse();
		var complete = service.updateResolutions(actor, partial.draft().id(),
				OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(partial.draft())),
				OrganisationExistingEmailStrategy.ERROR,
				List.of(decision(), new TeamColourDecision("Operations", "#ffffff", "#000000", TeamColourResolution.USE_IMPORTED)));
		assertThat(complete.resolutionsComplete()).isTrue();
		assertThat(complete.draft().issues()).isEqualTo(initial.draft().issues());
	}

	@Test void rejectsUnknownDuplicateAndDriftedDecisionTuplesWithoutReplacingDraft() {
		when(reader.read()).thenReturn(snapshot());
		var initial = service.create(actor, JSON.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR);
		for (var choices : List.of(List.of(decision(), decision()),
				List.of(new TeamColourDecision("Other", "#2563eb", "#4f46e5", TeamColourResolution.KEEP_CURRENT)),
				List.of(new TeamColourDecision("Engineering", "#000000", "#4f46e5", TeamColourResolution.KEEP_CURRENT)),
				List.of(new TeamColourDecision("Engineering", "#2563eb", "#000000", TeamColourResolution.KEEP_CURRENT)))) {
			assertThatThrownBy(() -> service.updateResolutions(actor, initial.draft().id(),
					OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(initial.draft())),
					OrganisationExistingEmailStrategy.ERROR, choices)).isInstanceOf(IllegalArgumentException.class);
			assertThat(service.currentWorkflow(actor)).contains(initial.draft());
		}
	}

	@Test void uploadCannotOverwriteAWorkflowChangedWhileReadingSnapshot() {
		var prior = draft(actor); session.replace(prior);
		var newer = OrganisationImportPreviewServiceTests.stored(UUID.randomUUID(), actor);
		when(reader.read()).thenAnswer(invocation -> { session.replace(newer); return snapshot(); });
		assertThatThrownBy(() -> service.create(actor, JSON.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThat(session.current(actor)).contains(newer);
	}

	@Test void lateFirstUploadCannotOverwriteANewerWorkflowForAnotherActor() {
		var newer = OrganisationImportPreviewServiceTests.stored(UUID.randomUUID(), UUID.randomUUID());
		when(reader.read()).thenAnswer(invocation -> { session.replace(newer); return snapshot(); });
		assertThatThrownBy(() -> service.create(actor, JSON.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThat(session.current(newer.actorId())).contains(newer);
	}

	@Test void etagIsIndependentOfActorAndCoversRepresentation() {
		var first = draft(actor);
		var otherActor = new StoredOrganisationImportDraft(first.id(), UUID.randomUUID(), first.document(), first.existingEmailStrategy(),
				first.snapshot(), first.issues(), first.teamColourConflicts(), first.teamColourDecisions(), first.version());
		assertThat(OrganisationImportDraftEtag.from(first)).isEqualTo(OrganisationImportDraftEtag.from(otherActor));
		var otherSettings = new StoredOrganisationImportDraft(first.id(), actor, first.document(), OrganisationExistingEmailStrategy.REPLACE,
				first.snapshot(), first.issues(), first.teamColourConflicts(), first.teamColourDecisions(), first.version());
		assertThat(OrganisationImportDraftEtag.from(first)).isNotEqualTo(OrganisationImportDraftEtag.from(otherSettings));
	}

	@Test void rejectsLateCompareAndReplace() {
		var racing = new OrganisationImportWorkflowSession() {
			@Override public synchronized boolean replaceDraftIfCurrent(UUID actorId, UUID expectedId,
					long version, StoredOrganisationImportWorkflow replacement) { return false; }
		};
		var initial = draft(actor); racing.replace(initial);
		var racingService = new OrganisationImportDraftService(racing, reader);
		assertThatThrownBy(() -> racingService.updateResolutions(actor, initial.id(),
				OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(initial)),
				OrganisationExistingEmailStrategy.SKIP, List.of(decision())))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThat(racing.current(actor)).contains(initial);
	}

	@ParameterizedTest @ValueSource(strings = {"", " ", "*", "W/\"value\"", "\"one\", \"two\"", "\"bad value\"", "unquoted"})
	void rejectsInvalidStrongValidators(String value) {
		assertThatThrownBy(() -> StrongEtag.parse(value)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> OrganisationImportDraftEtag.parse(value)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test void auditContainsOnlyCodesAndCounts() {
		var logger = (Logger) LoggerFactory.getLogger(OrganisationDataAudit.class);
		var appender = new ListAppender<ILoggingEvent>(); appender.start(); logger.addAppender(appender);
		try {
			when(reader.read()).thenReturn(snapshot());
			var initial = service.create(actor, JSON.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.ERROR);
			service.updateResolutions(actor, initial.draft().id(), OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(initial.draft())),
					OrganisationExistingEmailStrategy.ERROR, List.of(decision()));
			assertThatThrownBy(() -> service.create(actor, "{\"private@example.com\":1}".getBytes(StandardCharsets.UTF_8),
					OrganisationExistingEmailStrategy.ERROR)).isInstanceOf(OrganisationImportDraftService.InvalidDraftException.class);
			var messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
			assertThat(messages).anyMatch(s -> s.contains("operation=organisation_import_upload") && s.contains("teams=1"));
			assertThat(messages).anyMatch(s -> s.contains("keepCurrent=1") && s.contains("useImported=0"));
			assertThat(messages).anyMatch(s -> s.contains("issueCode=UNKNOWN_PROPERTY"));
			assertThat(String.join(" ", messages)).doesNotContain("Engineering", "#2563eb", "#4f46e5", "private@example.com", "orgVersion");
		} finally { logger.detachAppender(appender); appender.stop(); }
	}

	static TeamColourDecision decision() { return new TeamColourDecision("Engineering", "#2563eb", "#4f46e5", TeamColourResolution.KEEP_CURRENT); }
	static RevisionedOrganisationDataSnapshot snapshot() {
		return new RevisionedOrganisationDataSnapshot(12, OrganisationImportFixtures.snapshot(List.of(),
				List.of(new OrganisationDataSnapshot.TeamSnapshot(UUID.fromString("00000000-0000-0000-0000-000000000002"), "Engineering", "#2563eb")), List.of()));
	}
	static StoredOrganisationImportDraft draft(UUID actor) {
		var document = ((OrganisationJsonParseResult.Accepted) new OrganisationJsonParser().parse(JSON.getBytes(StandardCharsets.UTF_8))).document();
		return new StoredOrganisationImportDraft(UUID.randomUUID(), actor, document, OrganisationExistingEmailStrategy.ERROR,
				snapshot(), List.of(), List.of(new TeamColourConflict("Engineering", "#2563eb", "#4f46e5")), Map.of(), 0);
	}
}
