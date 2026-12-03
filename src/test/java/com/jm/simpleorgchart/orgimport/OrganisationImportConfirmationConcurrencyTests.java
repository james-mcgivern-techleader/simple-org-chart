package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

class OrganisationImportConfirmationConcurrencyTests extends OrganisationConfirmationTestSupport {
	@Autowired OrganisationImportConfirmationApplier applier;
	@Autowired OrganisationWriteGuard guard;
	@Autowired PlatformTransactionManager transactions;

	@Test void twoIdenticalRequestsCommitOnceAndReplayIdentically() throws Exception {
		var command=command(preview(changingDocument()));var start=new CountDownLatch(1);
		try(var executor=Executors.newFixedThreadPool(2)) {
			Callable<ImportConfirmationOutcome> task=()->{start.await();return applier.confirm(command);};
			var a=executor.submit(task);var b=executor.submit(task);start.countDown();
			var first=a.get(10,TimeUnit.SECONDS);var second=b.get(10,TimeUnit.SECONDS);
			assertThat(first.result()).isEqualTo(second.result());assertThat(first.applied()).isNotEqualTo(second.applied());
			assertThat(receipts.count()).isEqualTo(1);assertThat(revision()).isEqualTo(1);assertThat(users.count()).isEqualTo(5);
		}
	}
	@Test void twoKeysForSamePreviewCannotApplyTwice() throws Exception {
		var command=command(preview(changingDocument()));var other=new OrganisationImportConfirmationCommand(command.actorId(),new ImportIdempotencyKey(UUID.randomUUID()),command.fingerprint(),command.ifMatch(),command.preview());
		var start=new CountDownLatch(1);
		try(var executor=Executors.newFixedThreadPool(2)) {
			var a=executor.submit(()->{start.await();return catchResult(command);});var b=executor.submit(()->{start.await();return catchResult(other);});start.countDown();
			assertThat(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).anyMatch(ImportConfirmationOutcome.class::isInstance).anyMatch(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class::isInstance);
			assertThat(receipts.count()).isEqualTo(1);assertThat(revision()).isEqualTo(1);
		}
	}
	@Test void writeGuardSerializesConcurrentOrdinaryMutationAndRejectsStalePreview() throws Exception {
		var command=command(preview(changingDocument()));var locked=new CountDownLatch(1);var release=new CountDownLatch(1);
		try(var executor=Executors.newFixedThreadPool(2)) {
			var writer=executor.submit(()->new TransactionTemplate(transactions).executeWithoutResult(status->{var write=guard.lock(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(admin.getId()));locked.countDown();try {release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){throw new IllegalStateException(e);}teams.findById(team.getId()).orElseThrow().updateDetails("Existing","#ffffff");write.record(new com.jm.simpleorgchart.history.event.TeamHistoryEvent.DetailsChanged(new com.jm.simpleorgchart.history.OrganisationHistoryState.Team(team.getId(),"Existing","#112233"),new com.jm.simpleorgchart.history.OrganisationHistoryState.Team(team.getId(),"Existing","#ffffff"),Map.of()));}));
			assertThat(locked.await(10,TimeUnit.SECONDS)).isTrue();
			var confirmation=executor.submit(()->catchResult(command));
			try {assertThatThrownBy(()->confirmation.get(150,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);}finally{release.countDown();}
			writer.get(10,TimeUnit.SECONDS);
			assertThat(confirmation.get(10,TimeUnit.SECONDS)).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(receipts.count()).isZero();assertThat(users.count()).isEqualTo(3);assertThat(revision()).isEqualTo(1);
		}
	}
	@Test void twoPositionsRacingForOneOccupantCommitExactlyOneMove() throws Exception {
		UUID first = UUID.randomUUID(), second = UUID.randomUUID();
		var commands = new ArrayList<OrganisationImportConfirmationCommand>();
		for (UUID target : List.of(first, second)) {
			var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(
				new OrganisationDocumentV1.PositionEntry(replacement.getPositionId().toString(), role.getName(), team.getName(), admin.getPositionId().toString(), null),
				new OrganisationDocumentV1.PositionEntry(target.toString(), role.getName(), team.getName(), admin.getPositionId().toString(), replacement.getEmail().value())), List.of());
			var preview = preview(document); var tag = etag(preview);
			commands.add(new OrganisationImportConfirmationCommand(admin.getId(), new ImportIdempotencyKey(UUID.randomUUID()),
				ConfirmationFingerprint.from(preview.id(), tag), tag, preview));
		}
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var a = executor.submit(() -> { start.await(); return catchResult(commands.get(0)); });
			var b = executor.submit(() -> { start.await(); return catchResult(commands.get(1)); }); start.countDown();
			var results = List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
			assertThat(results).filteredOn(ImportConfirmationOutcome.class::isInstance).hasSize(1);
			assertThat(results).filteredOn(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class::isInstance).hasSize(1);
			UUID target = required("replace@example.com").getPositionId(); assertThat(target).isIn(first, second);
			assertThat(positions.count()).isEqualTo(4); assertThat(users.count()).isEqualTo(3);
			assertThat(receipts.count()).isEqualTo(1); assertThat(revision()).isEqualTo(1);
			assertThat(positions.findById(replacement.getPositionId())).isPresent();
			assertThat(required("omitted@example.com").getPositionId()).isEqualTo(omitted.getPositionId());
		}
	}
	Object catchResult(OrganisationImportConfirmationCommand command){try{return applier.confirm(command);}catch(RuntimeException e){return e;}}
}
