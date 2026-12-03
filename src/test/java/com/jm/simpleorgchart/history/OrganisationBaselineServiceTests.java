package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.history.event.JobRoleHistoryEvent;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.SetupStep;
import com.jm.simpleorgchart.setup.SetupWorkflowService;
import com.jm.simpleorgchart.team.TeamRequest;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserProfileCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@Sql(scripts = "/history/reset-unclaimed.sql")
class OrganisationBaselineServiceTests extends PostgresIntegrationTest {

	@Autowired OrganisationBaselineService baseline;
	@Autowired OrganisationHistoryStore store;
	@Autowired OrganisationHistoryStateReader reader;
	@Autowired OrganisationHistoryStateCodec codec;
	@Autowired ApplicationSetupService setupService;
	@Autowired ApplicationSetupRepository setup;
	@Autowired SetupWorkflowService workflow;
	@Autowired UserRepository users;
	@Autowired JdbcTemplate jdbc;
	@Autowired PlatformTransactionManager transactions;
	@Autowired JobRoleService jobRoles;
	private UUID owner;

	@BeforeEach
	void provisionOwner() {
		owner = new TransactionTemplate(transactions).execute(status -> {
			var user = users.save(User.provision("Initial owner", EmailAddress.of("owner@example.com"), Set.of(UserRole.USER)));
			setupService.claimFirstLogin(user);
			return user.getId();
		});
	}

	@Test
	void setupStepsRemainAtZeroAndCompletionCapturesFlushedStateExactlyOnce() {
		assertUnestablished();
		workflow.createJobRole(owner, new JobRoleRequest("Engineer"));
		assertUnestablished();
		workflow.createTeam(owner, new TeamRequest("Platform", "#123456"));
		assertUnestablished();
		workflow.completeProfile(owner, command("Completed owner"));

		var initial = store.pageBeforeRevision(null, 10);
		assertThat(initial).hasSize(1);
		assertThat(initial.getFirst().kind()).isEqualTo(OrganisationChangeKind.BASELINE);
		assertThat(initial.getFirst().revision()).isZero();
		assertThat(initial.getFirst().actorId()).isEqualTo(owner);
		assertThat(initial.getFirst().actorDisplayName()).isEqualTo("Completed owner");
		var checkpoint = store.loadCheckpointAtOrBefore(0).orElseThrow();
		var state = codec.decode(checkpoint, store);
		assertThat(state).isEqualTo(reader.readCurrent());
		assertThat(state.people().getFirst().fullName()).isEqualTo("Completed owner");
		assertThat(state.positions()).hasSize(1);
		assertThat(state.teams()).hasSize(1);
		assertThat(store.loadCursor()).contains(new StoredHistoryCursor(0, initial.getFirst().id(), null));
		assertThat(setup.findCurrentRevision()).contains(0L);

		workflow.completeProfile(owner, command("Must not be reapplied"));
		baseline.establish(owner, "Completed owner");
		assertThat(store.pageBeforeRevision(null, 10)).isEqualTo(initial);
		assertThat(reader.readCurrent()).isEqualTo(state);
	}

	@Test
	void baselineRetainsExistingPhotoBytesInItsAtomicTransaction() {
		readyForProfile();
		byte[] bytes={4,5,6};String digest=OrganisationHistoryBlobStoreTests.digest(bytes);
		jdbc.update("INSERT INTO person_photo(person_id,image_bytes,digest) VALUES(?,?,?)",owner,bytes,digest);
		workflow.completeProfile(owner,command("Owner"));
		assertThat(store.findBlob(digest)).hasValueSatisfying(value->assertThat(value).isEqualTo(bytes));
	}

	@Test
	void concurrentCompletionCreatesOneBaselineAndOneProfileMutation() throws Exception {
		readyForProfile();
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var results = List.of("First owner", "Second owner").stream().map(name -> executor.submit(() -> {
				assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
				return workflow.completeProfile(owner, command(name));
			})).toList();
			start.countDown();
			for (var result : results) assertThat(result.get(15, TimeUnit.SECONDS).step()).isEqualTo(SetupStep.COMPLETE);
		}
		assertThat(store.pageBeforeRevision(null, 10)).hasSize(1);
		assertThat(codec.decode(store.loadCheckpointAtOrBefore(0).orElseThrow(), store)).isEqualTo(reader.readCurrent());
		assertThat(setup.findCurrentRevision()).contains(0L);
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void firstOrdinaryCommitCannotInvalidateAReadThatCachedRevisionZero(boolean readStatus) throws Exception {
		readyForProfile();
		workflow.completeProfile(owner, command("Owner"));
		var cachedSetup = new CountDownLatch(1);
		var committed = new CountDownLatch(1);
		try (var executor = Executors.newSingleThreadExecutor()) {
			var result = executor.submit(() -> {
				var readTransaction = new TransactionTemplate(transactions);
				readTransaction.setReadOnly(true);
				return readTransaction.execute(status -> {
					var cached = setup.findSingleton().orElseThrow();
					assertThat(cached.getOrganisationRevision()).isZero();
					cachedSetup.countDown();
					await(committed);
					assertThat(setup.findCurrentRevision()).contains(1L);
					assertThat(cached.getOrganisationRevision()).isZero();
					return readStatus ? setupService.statusFor(owner).isEmpty() : setupService.isComplete();
				});
			});
			try {
				assertThat(cachedSetup.await(10, TimeUnit.SECONDS)).isTrue();
				commitFirstOrdinaryChange();
			}
			finally { committed.countDown(); }
			assertThat(result.get(10, TimeUnit.SECONDS)).isTrue();
		}
	}

	@Test
	void genuinelyConflictingRevisionZeroCursorRemainsAnIntegrityError() {
		readyForProfile();
		workflow.completeProfile(owner, command("Owner"));
		commitFirstOrdinaryChange();
		jdbc.update("UPDATE application_setup SET organisation_revision=0 WHERE id=1");
		assertThatThrownBy(setupService::isComplete).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("cursor conflicts with revision zero");
	}

	private void commitFirstOrdinaryChange() {
		new TransactionTemplate(transactions).executeWithoutResult(status -> {
			var floor = store.loadCursor().orElseThrow();
			var role = jobRoles.create("First ordinary role");
			var event = new JobRoleHistoryEvent.Created(new OrganisationHistoryState.JobRole(role.getId(), role.getName()), Map.of());
			var change = store.appendChangeSet(new OrganisationChangeSetDraft(1, Instant.now(), owner, "Owner",
					OrganisationChangeKind.ORDINARY, OrganisationChangeSource.ADMINISTRATOR_EDIT, null, null, null,
					floor.activeChangeSetId(), null, null, Map.of()), List.of(new OrganisationHistoryEventCodec().encode(event)));
			store.updateCursor(0, new StoredHistoryCursor(1, change.id(), null));
		});
	}

	private static void await(CountDownLatch latch) {
		try { assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue(); }
		catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new AssertionError(exception); }
	}

	@Test
	void baselinePersistenceFailureRollsBackProfileCompletionAndEveryHistoryRow() {
		readyForProfile();
		byte[] bytes={7,8,9};String digest=OrganisationHistoryBlobStoreTests.digest(bytes);
		jdbc.update("INSERT INTO person_photo(person_id,image_bytes,digest) VALUES(?,?,?)",owner,bytes,digest);
		jdbc.execute("ALTER TABLE organisation_history_cursor ADD CONSTRAINT test_reject_baseline CHECK (revision <> 0)");
		try {
			assertThatThrownBy(() -> workflow.completeProfile(owner, command("Failed owner"))).isInstanceOf(RuntimeException.class);
			assertThat(setup.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.PROFILE);
			assertThat(users.findById(owner).orElseThrow().getFullName()).isEqualTo("Initial owner");
			assertThat(jdbc.queryForObject("SELECT count(*) FROM org_position", Long.class)).isZero();
			assertThat(store.findBlob(digest)).isEmpty();
			assertUnestablished();
		}
		finally { jdbc.execute("ALTER TABLE organisation_history_cursor DROP CONSTRAINT test_reject_baseline"); }
	}

	@Test
	void completedApplicationWithoutBaselineFailsInsteadOfSilentlyRecreatingHistory() {
		readyForProfile();
		jdbc.update("UPDATE application_setup SET step='COMPLETE' WHERE id=1");
		assertThatThrownBy(setupService::isComplete).isInstanceOf(IllegalStateException.class).hasMessageContaining("history baseline");
		assertThatThrownBy(() -> setupService.statusFor(owner)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> workflow.completeProfile(owner, command("Repair"))).isInstanceOf(IllegalStateException.class);
		assertThat(store.pageBeforeRevision(null, 10)).isEmpty();
	}

	@Test
	void corruptedCheckpointBlocksCompletedSetupAccess() {
		readyForProfile();
		workflow.completeProfile(owner, command("Owner"));
		jdbc.update("UPDATE organisation_history_checkpoint SET payload='{}'::jsonb WHERE reason='BASELINE'");
		assertThatThrownBy(setupService::isComplete).isInstanceOf(IllegalStateException.class).hasMessageContaining("history baseline");
	}

	@Test
	void missingCursorIsAnIntegrityError() {
		readyForProfile();
		workflow.completeProfile(owner, command("Owner"));
		jdbc.update("DELETE FROM organisation_history_cursor");
		assertThatThrownBy(setupService::isComplete).isInstanceOf(IllegalStateException.class).hasMessageContaining("history baseline");
	}

	@Test
	void conflictingSetupProvenanceIsAnIntegrityError() {
		readyForProfile();
		workflow.completeProfile(owner, command("Owner"));
		jdbc.update("UPDATE application_setup SET owner_user_id=? WHERE id=1", UUID.randomUUID());
		assertThatThrownBy(setupService::isComplete).isInstanceOf(IllegalStateException.class).hasMessageContaining("history baseline");
	}

	@Test
	void incompleteSetupCannotEstablishBaselineAndCompletedRetryRejectsNonOwner() {
		assertThatThrownBy(() -> baseline.establish(owner, "Owner")).isInstanceOf(IllegalStateException.class);
		assertUnestablished();
		readyForProfile();
		workflow.completeProfile(owner, command("Owner"));
		assertThatThrownBy(() -> workflow.completeProfile(UUID.randomUUID(), command("Other")))
				.isInstanceOf(com.jm.simpleorgchart.setup.SetupOwnerRequiredException.class);
		assertThat(store.pageBeforeRevision(null, 10)).hasSize(1);
	}

	@Test
	void provenanceSurvivesDeletionOfItsOriginalLiveRows() {
		workflow.createJobRole(owner, new JobRoleRequest("Engineer"));
		workflow.createTeam(owner, new TeamRequest("Platform", "#123456"));
		workflow.completeProfile(owner, command("Owner"));
		var provenance = reader.readCurrent().setup();
		jdbc.update("DELETE FROM app_user");
		jdbc.update("DELETE FROM org_position");
		jdbc.update("DELETE FROM team");
		jdbc.update("DELETE FROM job_role");
		assertThat(reader.readCurrent().setup()).isEqualTo(provenance);
		assertThat(setupService.isComplete()).isTrue();
		assertThat(codec.decode(store.loadCheckpointAtOrBefore(0).orElseThrow(), store).setup()).isEqualTo(provenance);
	}

	private void readyForProfile() {
		workflow.createJobRole(owner, new JobRoleRequest("Engineer"));
		workflow.skipTeam(owner);
	}
	private UserProfileCommand command(String name) { return new UserProfileCommand(name, null, null, UUID.randomUUID(), null); }
	private void assertUnestablished() {
		assertThat(setup.findCurrentRevision()).contains(0L);
		assertThat(store.pageBeforeRevision(null, 10)).isEmpty();
		assertThat(store.loadCheckpointAtOrBefore(0)).isEmpty();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_checkpoint_fragment", Long.class)).isZero();
		assertThat(store.loadCursor()).isEmpty();
	}
}
