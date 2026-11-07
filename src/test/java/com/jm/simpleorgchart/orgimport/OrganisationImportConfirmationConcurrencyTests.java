package com.jm.simpleorgchart.orgimport;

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
			Callable<OrganisationImportConfirmationOutcome> task=()->{start.await();return applier.confirm(command);};
			var a=executor.submit(task);var b=executor.submit(task);start.countDown();
			var first=a.get(10,TimeUnit.SECONDS);var second=b.get(10,TimeUnit.SECONDS);
			assertThat(first.result()).isEqualTo(second.result());assertThat(first.applied()).isNotEqualTo(second.applied());
			assertThat(receipts.count()).isEqualTo(1);assertThat(revision()).isEqualTo(1);assertThat(users.count()).isEqualTo(5);
		}
	}
	@Test void twoKeysForSamePreviewCannotApplyTwice() throws Exception {
		var command=command(preview(changingDocument()));var other=new OrganisationImportConfirmationCommand(command.actorId(),new OrganisationImportIdempotencyKey(UUID.randomUUID()),command.fingerprint(),command.ifMatch(),command.preview());
		var start=new CountDownLatch(1);
		try(var executor=Executors.newFixedThreadPool(2)) {
			var a=executor.submit(()->{start.await();return catchResult(command);});var b=executor.submit(()->{start.await();return catchResult(other);});start.countDown();
			assertThat(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).anyMatch(OrganisationImportConfirmationOutcome.class::isInstance).anyMatch(OrganisationImportAlreadyConfirmedException.class::isInstance);
			assertThat(receipts.count()).isEqualTo(1);assertThat(revision()).isEqualTo(1);
		}
	}
	@Test void writeGuardSerializesConcurrentOrdinaryMutationAndRejectsStalePreview() throws Exception {
		var command=command(preview(changingDocument()));var locked=new CountDownLatch(1);var release=new CountDownLatch(1);
		try(var executor=Executors.newFixedThreadPool(2)) {
			var writer=executor.submit(()->new TransactionTemplate(transactions).executeWithoutResult(status->{var write=guard.lock();locked.countDown();try {release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){throw new IllegalStateException(e);}teams.findById(team.getId()).orElseThrow().updateDetails("Existing","#ffffff");write.markChanged();}));
			assertThat(locked.await(10,TimeUnit.SECONDS)).isTrue();
			var confirmation=executor.submit(()->catchResult(command));
			try {assertThatThrownBy(()->confirmation.get(150,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);}finally{release.countDown();}
			writer.get(10,TimeUnit.SECONDS);
			assertThat(confirmation.get(10,TimeUnit.SECONDS)).isInstanceOf(OrganisationImportConfirmationPreconditionException.class);
			assertThat(receipts.count()).isZero();assertThat(users.count()).isEqualTo(3);assertThat(revision()).isEqualTo(1);
		}
	}
	Object catchResult(OrganisationImportConfirmationCommand command){try{return applier.confirm(command);}catch(RuntimeException e){return e;}}
}
