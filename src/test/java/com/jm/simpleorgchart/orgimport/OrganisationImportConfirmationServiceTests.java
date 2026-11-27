package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.core.read.ListAppender;
import ch.qos.logback.classic.spi.ILoggingEvent;

class OrganisationImportConfirmationServiceTests extends OrganisationConfirmationTestSupport {
	@Autowired OrganisationImportConfirmationApplier applier;
	@Autowired OrganisationExportService export;
	OrganisationImportWorkflowSession session = new OrganisationImportWorkflowSession();
	OrganisationImportConfirmationService service() { return new OrganisationImportConfirmationService(receipts,session,applier); }

	@Test void identicalReplaySurvivesSessionLossAndPreviewCannotUseSecondKey() {
		var preview=preview(changingDocument()); session.replace(preview);
		var result=service().confirm(admin.getId(),preview.id(),key,etag(preview));
		assertThat(((StoredOrganisationImportPreview)session.current(admin.getId()).orElseThrow()).confirmed()).isTrue();
		var before=database();
		assertThat(service().confirm(admin.getId(),preview.id(),key,etag(preview))).isEqualTo(result);
		session=new OrganisationImportWorkflowSession();
		assertThat(service().confirm(admin.getId(),preview.id(),key,etag(preview))).isEqualTo(result);
		assertThatThrownBy(() -> service().confirm(admin.getId(),preview.id(),new ImportIdempotencyKey(UUID.randomUUID()),etag(preview))).isInstanceOf(OrganisationImportAlreadyConfirmedException.class);
		assertThatThrownBy(() -> service().confirm(admin.getId(),preview.id(),key,StrongEtag.parse("\"different\""))).isInstanceOf(OrganisationImportIdempotencyKeyReusedException.class);
		assertThat(database()).isEqualTo(before);
	}

	@Test void exportedFixtureUploadedEvaluatedConfirmedAndReplayedAfterSessionClearIsAnExactNoop() {
		teams.saveAndFlush(com.jm.simpleorgchart.team.Team.create("Unused team", "#abcdef"));
		roles.saveAndFlush(com.jm.simpleorgchart.jobrole.JobRole.create("Unused role"));
		// xmin catches any UPDATE even for catalogue tables which do not have an optimistic version column.
		var versions=entityVersions(); var before=database();
		var drafts=new OrganisationImportDraftService(session,snapshots);
		var draft=drafts.create(admin.getId(),export.export(),OrganisationExistingEmailStrategy.REPLACE).draft();
		var preview=(StoredOrganisationImportPreview)new OrganisationImportPreviewService(session,snapshots)
				.generate(admin.getId(),draft.id(),OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(draft)));
		var result=service().confirm(admin.getId(),preview.id(),key,etag(preview));
		assertThat(result).isEqualTo(new OrganisationImportConfirmationResult(preview.id(),0,0,0,0,0,0,0,0,0));
		assertThat(database().subList(0,6)).isEqualTo(before.subList(0,6));
		assertThat(entityVersions()).isEqualTo(versions);
		assertThat(receipts.findByPreviewId(preview.id())).get().extracting(OrganisationImportConfirmationReceipt::result).isEqualTo(result);
		session=new OrganisationImportWorkflowSession(); var persisted=database();
		assertThat(service().confirm(admin.getId(),preview.id(),key,etag(preview))).isEqualTo(result);
		assertThat(database()).isEqualTo(persisted); assertThat(entityVersions()).isEqualTo(versions);
	}

	@Test void missingForeignSupersededAndInvalidPreviewsNeverWrite() {
		var preview=preview(changingDocument()); var before=database();
		assertThatThrownBy(() -> service().confirm(admin.getId(),preview.id(),key,etag(preview))).isInstanceOf(OrganisationImportPreviewNotFoundException.class);
		session.replace(preview);
		assertThatThrownBy(() -> service().confirm(UUID.randomUUID(),preview.id(),key,etag(preview))).isInstanceOf(OrganisationImportPreviewNotFoundException.class);
		session.replace(preview(OrganisationImportFixtures.document(List.of(),List.of(),List.of())));
		assertThatThrownBy(() -> service().confirm(admin.getId(),preview.id(),key,etag(preview))).isInstanceOf(OrganisationImportPreviewNotFoundException.class);
		var invalid=preview(OrganisationImportFixtures.document(List.of(),List.of(),List.of(new OrganisationDocumentV1.PersonEntry("Admin", "admin@example.com",null,false))));
		session.replace(invalid);
		assertThatThrownBy(() -> service().confirm(admin.getId(),invalid.id(),key,etag(invalid))).isInstanceOf(OrganisationImportPreviewNotConfirmableException.class);
		assertThat(database()).isEqualTo(before);
	}

	@Test void failuresAndSuccessAuditContainOnlyFixedOutcomesAndCounts() {
		var logger=(Logger)LoggerFactory.getLogger(OrganisationImportConfirmationService.class);
		var appender=new ListAppender<ILoggingEvent>(); appender.start(); logger.addAppender(appender);
		try {
			var preview=preview(changingDocument()); session.replace(preview);
			service().confirm(admin.getId(),preview.id(),key,etag(preview));
			service().confirm(admin.getId(),preview.id(),key,etag(preview));
			assertThatThrownBy(() -> service().confirm(admin.getId(),preview.id(),key,StrongEtag.parse("\"private@example.com\""))).isInstanceOf(OrganisationImportIdempotencyKeyReusedException.class);
			String logs=appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("",(a,b)->a+"\n"+b);
			assertThat(logs).contains("outcome=applied", "outcome=replayed", "outcome=idempotency_conflict", "createdPeople=2", "recolouredTeams=1")
				.doesNotContain("@", "#445566", "Admin", "Supplier", preview.id().toString(),key.value().toString(),admin.getId().toString());
			assertThat(appender.list).allSatisfy(event -> assertThat(event.getThrowableProxy()).isNull());
		} finally { logger.detachAppender(appender); appender.stop(); }
	}
	List<String> entityVersions() {
		return List.of("app_user","team","job_role").stream().map(t -> jdbc.queryForObject("SELECT string_agg(id::text || ':' || xmin::text, ',' ORDER BY id) FROM "+t,String.class)).toList();
	}
}
