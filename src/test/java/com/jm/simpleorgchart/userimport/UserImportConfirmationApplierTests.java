package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROFILE_PENDING;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.PlannedPerson;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@Sql(statements = {
		"DELETE FROM user_import_confirmation_receipt",
		"DELETE FROM user_identity",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportConfirmationApplierTests extends PostgresIntegrationTest {

	private UUID ACTOR_ID;
	private static final UUID PREVIEW_ID = UUID.fromString("019b2000-0000-7000-8000-000000000002");
	private static final UUID OTHER_PREVIEW_ID = UUID.fromString("019b2000-0000-7000-8000-000000000004");
	private static final ImportIdempotencyKey IDEMPOTENCY_KEY =
			ImportIdempotencyKey.parse("019b2000-0000-7000-8000-000000000003");
	private static final ImportIdempotencyKey OTHER_IDEMPOTENCY_KEY =
			ImportIdempotencyKey.parse("019b2000-0000-7000-8000-000000000005");
	private static final TeamImportReference.Proposed NEW_TEAM = new TeamImportReference.Proposed("platform");
	private static final JobRoleImportReference.Proposed NEW_ROLE =
			new JobRoleImportReference.Proposed("principal engineer");
	private static final UserImportReference.Proposed REPORT = proposed("report");
	private static final UserImportReference.Proposed MANAGER = proposed("manager");
	private static final UserImportReference.Proposed LEAD = proposed("lead");

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired
	private UserImportConfirmationApplier applier;

	@Autowired
	private UserImportConfirmationReceiptRepository receiptRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void createsCataloguesAndForwardManagedUsersThenReplacesExistingUsersAtomically() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportProposal proposal = changingProposal(existing);
		UserImportConfirmationCommand command = command(PREVIEW_ID, IDEMPOTENCY_KEY, proposal, 0);

		ImportConfirmationOutcome outcome = applier.confirm(command);

		assertThat(outcome.applied()).isTrue();
		assertThat(outcome.result()).isEqualTo(new UserImportConfirmationResult(PREVIEW_ID, 3, 1, 1, 1, 1));
		assertThat(receiptRepository.findById(new ConfirmationReceiptId(ACTOR_ID, IDEMPOTENCY_KEY.value())))
				.get().extracting(UserImportConfirmationReceipt::result).isEqualTo(outcome.result());

		Team createdTeam = teamRepository.findAllByOrderByIdAsc().stream()
				.filter(team -> team.getName().equals("Platform"))
				.findFirst().orElseThrow();
		JobRole createdRole = jobRoleRepository.findAllByOrderByIdAsc().stream()
				.filter(role -> role.getName().equals("Principal Engineer"))
				.findFirst().orElseThrow();
		User report = requiredUser("report@example.com");
		User manager = requiredUser("manager@example.com");
		User lead = requiredUser("lead@example.com");
		User replacement = requiredUser("replacement@example.com");

		assertThat(report.getId().version()).isEqualTo(7);
		assertThat(List.of(report, manager, lead)).allSatisfy(user -> assertThat(user.getPositionId().version()).isEqualTo(7));
		assertThat(replacement.getPositionId()).isEqualTo(existing.replacement().getPositionId());
		assertThat(manager.getId().version()).isEqualTo(7);
		assertThat(lead.getId().version()).isEqualTo(7);
		assertThat(Set.of(report.getId(), manager.getId(), lead.getId())).hasSize(3);
		assertThat(positionRepository.findById(report.getPositionId()).orElseThrow().getManagerPositionId()).isEqualTo(manager.getPositionId());
		assertThat(positionRepository.findById(manager.getPositionId()).orElseThrow().getManagerPositionId()).isEqualTo(lead.getPositionId());
		assertThat(positionRepository.findById(lead.getPositionId()).orElseThrow().getManagerPositionId()).isEqualTo(existing.administrator().getPositionId());
		assertThat(positionRepository.findById(replacement.getPositionId()).orElseThrow().getManagerPositionId()).isEqualTo(lead.getPositionId());
		assertThat(List.of(report, manager, lead, replacement))
				.allSatisfy(user -> {
					assertThat(positionRepository.findById(user.getPositionId()).orElseThrow().getTeamId()).isEqualTo(createdTeam.getId());
					assertThat(positionRepository.findById(user.getPositionId()).orElseThrow().getJobRole().getId()).isEqualTo(createdRole.getId());
				});
		assertThat(report.getSupplierName()).isEqualTo("Delivery Partner");
		assertThat(replacement.getFullName()).isEqualTo("Updated Replacement");
		assertThat(replacement.getRoles()).containsExactlyInAnyOrder(USER, ADMIN);
		assertThat(userRepository.count()).isEqualTo(5);
		assertThat(teamRepository.count()).isEqualTo(2);
		assertThat(jobRoleRepository.count()).isEqualTo(2);
		assertThat(committedRevision()).isEqualTo(1);
	}

	@Test
	void identicalReplacementPersistsANoopReceiptWithoutDirtyingUserOrRevision() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportProposal proposal = noOpProposal(existing);
		long rowVersionBefore = rowVersion(existing.replacement().getId());
		List<java.util.Map<String, Object>> positionsBefore = jdbcTemplate.queryForList("SELECT * FROM org_position ORDER BY id");

		ImportConfirmationOutcome outcome = applier.confirm(
				command(PREVIEW_ID, IDEMPOTENCY_KEY, proposal, 0));

		UserImportConfirmationResult expected =
				new UserImportConfirmationResult(PREVIEW_ID, 0, 0, 0, 0, 0);
		assertThat(outcome).isEqualTo(new ImportConfirmationOutcome(expected, true));
		assertThat(jdbcTemplate.queryForList("SELECT * FROM org_position ORDER BY id")).isEqualTo(positionsBefore);
		assertThat(receiptRepository.count()).isEqualTo(1);
		assertThat(receiptRepository.findById(new ConfirmationReceiptId(ACTOR_ID, IDEMPOTENCY_KEY.value())))
				.get().extracting(UserImportConfirmationReceipt::result).isEqualTo(expected);
		assertThat(rowVersion(existing.replacement().getId())).isEqualTo(rowVersionBefore);
		assertThat(committedRevision()).isZero();
	}

	@Test
	void staleLockedRevisionFailsBeforeWritesAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		StoredUserImportPreview preview = preview(PREVIEW_ID, changingProposal(existing), 0);
		UserImportConfirmationCommand command = command(preview, IDEMPOTENCY_KEY, 1);
		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = 1 WHERE id = 1");
		DatabaseSnapshot before = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(command));

		assertThat(failure)
				.isExactlyInstanceOf(ImportProtocolException.class)
				.hasMessage("User import confirmation precondition failed");
		assertThat(((ImportProtocolException) failure).failure())
				.isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED);
		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void mismatchedEtagFailsBeforeWritesAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		StoredUserImportPreview preview = preview(PREVIEW_ID, changingProposal(existing), 0);
		StrongEtag mismatched = StrongEtag.parse("\"mismatched\"");
		UserImportConfirmationCommand command = new UserImportConfirmationCommand(
				ACTOR_ID,
				IDEMPOTENCY_KEY,
				ConfirmationFingerprint.from(PREVIEW_ID, mismatched),
				mismatched,
				preview);
		DatabaseSnapshot before = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(command));

		assertThat(failure)
				.isExactlyInstanceOf(ImportProtocolException.class)
				.hasMessage("User import confirmation precondition failed");
		assertThat(((ImportProtocolException) failure).failure())
				.isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED);
		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void brokenProposalFailsBeforeWritesAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportReference.Existing missingManager = new UserImportReference.Existing(UUID.randomUUID());
		PlannedPerson brokenAdministrator = new PlannedPerson(
				new UserImportReference.Existing(existing.administrator().getId()),
				null,
				existing.administrator().getFullName(),
				existing.administrator().getEmail(),
				missingManager,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()),
				null,
				Set.of(USER, ADMIN),
				COMPLETE);
		UserImportProposal broken = ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(brokenAdministrator)),
				List.of(), List.of(), List.of(), List.of());
		DatabaseSnapshot before = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(
				command(PREVIEW_ID, IDEMPOTENCY_KEY, broken, 0)));

		assertThat(failure)
				.isExactlyInstanceOf(InvalidUserImportProposalException.class)
				.hasMessage("User import proposal is invalid");
		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void finalStateMismatchRollsBackEveryWriteAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		PlannedPerson administrator = existing(existing.administrator(), null,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()));
		PlannedPerson replacement = new PlannedPerson(
				new UserImportReference.Existing(existing.replacement().getId()),
				1L,
				"Changed Before Final Validation",
				existing.replacement().getEmail(),
				new UserImportReference.Existing(existing.administrator().getId()),
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()),
				"  External Partners  ",
				existing.replacement().getRoles(),
				COMPLETE);
		UserImportProposal mismatched = ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(administrator, replacement)),
				List.of(), List.of(), List.of(), List.of(replacement));
		DatabaseSnapshot before = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(
				command(PREVIEW_ID, IDEMPOTENCY_KEY, mismatched, 0)));

		assertThat(failure)
				.isExactlyInstanceOf(InvalidUserImportProposalException.class)
				.hasMessage("User import proposal is invalid");
		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void triggerCycleInAnOmittedVacantPositionRollsBackEveryAggregate() {
		ExistingOrganisation existing = existingOrganisation();
		Position vacantManager = positionRepository.saveAndFlush(Position.create(null, null, existing.role()));
		Position vacantReport = positionRepository.saveAndFlush(
				Position.create(vacantManager.getId(), null, existing.role()));
		UserImportProposal changing = changingProposal(existing);
		List<ProposedPosition> positions = new ArrayList<>(changing.organisation().positions());
		positions.add(new ProposedPosition(new PositionImportReference.Existing(vacantManager.getId()), null,
				null, null, new JobRoleImportReference.Existing(existing.role().getId())));
		positions.add(new ProposedPosition(new PositionImportReference.Existing(vacantReport.getId()), null,
				new PositionImportReference.Existing(vacantManager.getId()), null,
				new JobRoleImportReference.Existing(existing.role().getId())));
		UserImportProposal proposal = new UserImportProposal(
				new ProposedOrganisation(changing.organisation().users(), positions), changing.newJobRoles(),
				changing.newTeams(), changing.newUsers(), changing.replacements());
		DatabaseSnapshot before = snapshot();
		installCorruptingUserInsertTrigger("UPDATE org_position SET manager_position_id = '%s'::uuid WHERE id = '%s'::uuid;"
				.formatted(vacantReport.getId(), vacantManager.getId()));
		try {
			Throwable failure = catchThrowable(() -> applier.confirm(
					command(PREVIEW_ID, IDEMPOTENCY_KEY, proposal, 0)));

			assertThat(failure).isExactlyInstanceOf(InvalidUserImportProposalException.class)
					.hasMessage("User import proposal is invalid");
			assertThat(snapshot()).isEqualTo(before);
		} finally {
			removeCorruptingUserInsertTrigger();
		}
	}

	@Test
	void triggerChangeToARetainedPersonRollsBackEveryAggregate() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportProposal proposal = changingProposal(existing);
		DatabaseSnapshot before = snapshot();
		installCorruptingUserInsertTrigger("UPDATE app_user SET full_name = 'Database changed name' WHERE id = '%s'::uuid;"
				.formatted(existing.administrator().getId()));
		try {
			Throwable failure = catchThrowable(() -> applier.confirm(
					command(PREVIEW_ID, IDEMPOTENCY_KEY, proposal, 0)));

			assertThat(failure).isExactlyInstanceOf(InvalidUserImportProposalException.class)
					.hasMessage("User import proposal is invalid");
			assertThat(snapshot()).isEqualTo(before);
		} finally {
			removeCorruptingUserInsertTrigger();
		}
	}

	private void installCorruptingUserInsertTrigger(String mutation) {
		jdbcTemplate.execute("""
				CREATE FUNCTION test_corrupt_csv_retained_state() RETURNS trigger AS $$
				BEGIN
				  %s
				  RETURN NEW;
				END;
				$$ LANGUAGE plpgsql
				""".formatted(mutation));
		jdbcTemplate.execute("""
				CREATE TRIGGER test_corrupt_csv_retained_state AFTER INSERT ON app_user
				FOR EACH ROW EXECUTE FUNCTION test_corrupt_csv_retained_state()
				""");
	}

	private void removeCorruptingUserInsertTrigger() {
		jdbcTemplate.execute("DROP TRIGGER test_corrupt_csv_retained_state ON app_user");
		jdbcTemplate.execute("DROP FUNCTION test_corrupt_csv_retained_state()");
	}

	@Test
	void namedDatabaseConstraintFailureRollsBackAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		PlannedPerson administrator = existing(existing.administrator(), null,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()));
		TeamImportReference.Proposed invalidTeam = new TeamImportReference.Proposed("invalid team");
		UserImportProposal constrained = ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(administrator, existing(existing.replacement(), null, new TeamImportReference.Existing(existing.team().getId()), new JobRoleImportReference.Existing(existing.role().getId())))),
				List.of(),
				List.of(new ProposedTeam(invalidTeam, "Invalid Team", "#gggggg", 1)),
				List.of(),
				List.of());
		DatabaseSnapshot before = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(
				command(PREVIEW_ID, IDEMPOTENCY_KEY, constrained, 0)));

		assertThat(failure).isInstanceOf(RuntimeException.class);
		assertThat(causeContains(failure, "ck_team_colour_hex")).isTrue();
		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void optimisticLockFailureRollsBackAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportConfirmationCommand command = command(
				PREVIEW_ID, IDEMPOTENCY_KEY, changingReplacementProposal(existing), 0);
		AtomicReference<DatabaseSnapshot> before = new AtomicReference<>();

		Throwable failure = catchThrowable(() -> transaction().executeWithoutResult(status -> {
			userRepository.findById(existing.replacement().getId()).orElseThrow();
			requiresNew().executeWithoutResult(inner -> jdbcTemplate.update(
					"UPDATE app_user SET row_version = row_version + 1 WHERE id = ?",
					existing.replacement().getId()));
			before.set(snapshot());
			applier.confirm(command);
		}));

		assertThat(failure).isInstanceOf(RuntimeException.class);
		assertThat(hasCauseNamed(failure, "OptimisticLock")).isTrue();
		assertThat(snapshot()).isEqualTo(before.get());
	}

	@Test
	void revisionOverflowRollsBackAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = ? WHERE id = 1", Long.MAX_VALUE);
		jdbcTemplate.update("""
				INSERT INTO organisation_change_set(id,revision,committed_at,actor_id,actor_display_name,kind,source,parent_change_set_id,parent_revision,summary_arguments)
				SELECT ?,?,CURRENT_TIMESTAMP,?,'Administrator','ORDINARY','ADMINISTRATOR_EDIT',id,0,'{}'
				FROM organisation_change_set WHERE revision=0
				""", UUID.randomUUID(), Long.MAX_VALUE, ACTOR_ID);
		jdbcTemplate.update("UPDATE organisation_history_cursor SET revision = ? WHERE id = 1", Long.MAX_VALUE);
		UserImportConfirmationCommand command = command(
				PREVIEW_ID, IDEMPOTENCY_KEY, changingReplacementProposal(existing), Long.MAX_VALUE);
		DatabaseSnapshot before = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(command));

		assertThat(failure).isExactlyInstanceOf(ArithmeticException.class).hasMessage("long overflow");
		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void receiptInsertionFailureRollsBackAndLeavesTheExactSnapshotUnchanged() {
		ExistingOrganisation existing = existingOrganisation();
		installFailingReceiptTrigger();
		try {
			DatabaseSnapshot before = snapshot();

			Throwable failure = catchThrowable(() -> applier.confirm(
					command(PREVIEW_ID, IDEMPOTENCY_KEY, changingProposal(existing), 0)));

			assertThat(failure).isInstanceOf(RuntimeException.class);
			assertThat(causeContains(failure, "test receipt insertion failure")).isTrue();
			assertThat(snapshot()).isEqualTo(before);
		}
		finally {
			removeFailingReceiptTrigger();
		}
	}

	@Test
	void sameActorKeyAndFingerprintReplaysPersistedResultWithoutMutation() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportConfirmationCommand command = command(
				PREVIEW_ID, IDEMPOTENCY_KEY, changingProposal(existing), 0);
		ImportConfirmationOutcome initial = applier.confirm(command);
		DatabaseSnapshot beforeReplay = snapshot();

		ImportConfirmationOutcome replay = applier.confirm(command);

		assertThat(replay).isEqualTo(new ImportConfirmationOutcome(initial.result(), false));
		assertThat(snapshot()).isEqualTo(beforeReplay);
	}

	@Test
	void sameActorKeyWithDifferentFingerprintConflictsWithoutMutation() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportConfirmationCommand initial = command(
				PREVIEW_ID, IDEMPOTENCY_KEY, changingProposal(existing), 0);
		applier.confirm(initial);
		StoredUserImportPreview otherPreview = preview(OTHER_PREVIEW_ID, changingProposal(existing), 1);
		UserImportConfirmationCommand conflicting = command(otherPreview, IDEMPOTENCY_KEY, 1);
		DatabaseSnapshot beforeConflict = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(conflicting));

		assertThat(failure)
				.isInstanceOfSatisfying(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(
								com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED))
				.hasMessage("User import idempotency key has already been used");
		assertThat(snapshot()).isEqualTo(beforeConflict);
	}

	@Test
	void samePreviewUnderAnotherKeyIsAlreadyConfirmedWithoutMutation() {
		ExistingOrganisation existing = existingOrganisation();
		UserImportConfirmationCommand initial = command(
				PREVIEW_ID, IDEMPOTENCY_KEY, changingProposal(existing), 0);
		applier.confirm(initial);
		UserImportConfirmationCommand conflicting = new UserImportConfirmationCommand(
				ACTOR_ID,
				OTHER_IDEMPOTENCY_KEY,
				initial.fingerprint(),
				initial.ifMatch(),
				initial.preview());
		DatabaseSnapshot beforeConflict = snapshot();

		Throwable failure = catchThrowable(() -> applier.confirm(conflicting));

		assertThat(failure)
				.isExactlyInstanceOf(ImportProtocolException.class)
				.hasMessage("User import preview is not confirmable");
		assertThat(((ImportProtocolException) failure).failure())
				.isEqualTo(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		assertThat(snapshot()).isEqualTo(beforeConflict);
	}

	private ExistingOrganisation existingOrganisation() {
		Team team = teamRepository.saveAndFlush(Team.create("Existing Team", "#112233"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Existing Role"));
		User administrator = ImportTestFixtures.createUser(positionRepository, "Administrator", email("administrator"), null, team.getId(), role,
				Set.of(USER, ADMIN));
		administrator.completeProfile();
		userRepository.saveAndFlush(administrator);
		ACTOR_ID = administrator.getId();
		User replacement = ImportTestFixtures.createUser(positionRepository, "Before Replacement", email("replacement"), administrator.getId(),
				team.getId(), role, Set.of(USER));
		replacement.completeProfile();
		userRepository.saveAndFlush(replacement);
		return new ExistingOrganisation(administrator, replacement, team, role);
	}

	private UserImportProposal changingProposal(ExistingOrganisation existing) {
		PlannedPerson administrator = existing(existing.administrator(), null,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()));
		PlannedPerson replacement = new PlannedPerson(new UserImportReference.Existing(existing.replacement().getId()),
				1L, "Updated Replacement", existing.replacement().getEmail(), LEAD, NEW_TEAM, NEW_ROLE, null,
				Set.of(USER, ADMIN), COMPLETE);
		PlannedPerson report = newUser(REPORT, 2, "Report", MANAGER, "Delivery Partner");
		PlannedPerson manager = newUser(MANAGER, 3, "Manager", LEAD, null);
		PlannedPerson lead = newUser(LEAD, 4, "Lead", new UserImportReference.Existing(existing.administrator().getId()), null);
		return ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(administrator, replacement, report, manager, lead)),
				List.of(new ProposedJobRole(NEW_ROLE, "Principal Engineer", 2)),
				List.of(new ProposedTeam(NEW_TEAM, "Platform", "#445566", 2)),
				List.of(report, manager, lead),
				List.of(replacement));
	}

	private UserImportProposal noOpProposal(ExistingOrganisation existing) {
		PlannedPerson administrator = existing(existing.administrator(), null,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()));
		PlannedPerson identicalReplacement = existing(existing.replacement(), 1L,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()));
		return ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(administrator, identicalReplacement)),
				List.of(), List.of(), List.of(), List.of(identicalReplacement));
	}

	private UserImportProposal changingReplacementProposal(ExistingOrganisation existing) {
		PlannedPerson administrator = existing(existing.administrator(), null,
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()));
		PlannedPerson replacement = new PlannedPerson(
				new UserImportReference.Existing(existing.replacement().getId()),
				1L,
				"Changed Replacement",
				existing.replacement().getEmail(),
				new UserImportReference.Existing(existing.administrator().getId()),
				new TeamImportReference.Existing(existing.team().getId()),
				new JobRoleImportReference.Existing(existing.role().getId()),
				null,
				existing.replacement().getRoles(),
				COMPLETE);
		return ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(administrator, replacement)),
				List.of(), List.of(), List.of(), List.of(replacement));
	}

	private UserImportConfirmationCommand command(UUID previewId, ImportIdempotencyKey key,
			UserImportProposal proposal, long revision) {
		StoredUserImportPreview preview = preview(previewId, proposal, revision);
		return command(preview, key, revision);
	}

	private StoredUserImportPreview preview(UUID previewId, UserImportProposal proposal, long revision) {
		return new StoredUserImportPreview(
				previewId,
				ACTOR_ID,
				settings(),
				new ParsedImportSource(FirstRow.DATA, List.of(), 1, List.of()),
				revision,
				List.of(),
				List.of(),
				proposal.newTeams().stream()
						.map(team -> new UserImportTeamReview(team.name(), team.colour(), 0)).toList(),
				proposal.newJobRoles().stream()
						.map(jobRole -> new UserImportJobRoleReview(jobRole.name(), 0)).toList(),
				0,
				Optional.of(proposal));
	}

	private UserImportConfirmationCommand command(StoredUserImportPreview preview,
			ImportIdempotencyKey key, long currentRevision) {
		StrongEtag etag = StrongEtag.parse(
				UserImportPreviewEtag.from(new UserImportPreviewView(preview, currentRevision)));
		return new UserImportConfirmationCommand(ACTOR_ID, key,
				ConfirmationFingerprint.from(preview.id(), etag), etag, preview);
	}

	private User requiredUser(String email) {
		return userRepository.findByEmail(EmailAddress.of(email)).orElseThrow();
	}

	private long committedRevision() {
		return jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private long rowVersion(UUID userId) {
		return jdbcTemplate.queryForObject("SELECT row_version FROM app_user WHERE id = ?", Long.class, userId);
	}

	private TransactionTemplate transaction() {
		return new TransactionTemplate(transactionManager);
	}

	private TransactionTemplate requiresNew() {
		TransactionTemplate template = new TransactionTemplate(transactionManager);
		template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		return template;
	}

	private DatabaseSnapshot snapshot() {
		long revision = committedRevision();
		List<DatabaseUser> users = jdbcTemplate.query("""
				SELECT u.id, full_name, email, position.manager_position_id AS manager_id, position.team_id, position.job_role_id,
				       supplier_name, onboarding_state, u.row_version
				FROM app_user u LEFT JOIN org_position position ON position.id = u.position_id
				ORDER BY u.id
				""", (resultSet, row) -> new DatabaseUser(
				resultSet.getObject("id", UUID.class),
				resultSet.getString("full_name"),
				resultSet.getString("email"),
				resultSet.getObject("manager_id", UUID.class),
				resultSet.getObject("team_id", UUID.class),
				resultSet.getObject("job_role_id", UUID.class),
				resultSet.getString("supplier_name"),
				resultSet.getString("onboarding_state"),
				resultSet.getLong("row_version")));
		List<DatabaseUserRole> roles = jdbcTemplate.query("""
				SELECT user_id, role FROM app_user_role ORDER BY user_id, role
				""", (resultSet, row) -> new DatabaseUserRole(
				resultSet.getObject("user_id", UUID.class), resultSet.getString("role")));
		List<DatabaseTeam> teams = jdbcTemplate.query("""
				SELECT id, name, colour FROM team ORDER BY id
				""", (resultSet, row) -> new DatabaseTeam(
				resultSet.getObject("id", UUID.class), resultSet.getString("name"), resultSet.getString("colour")));
		List<DatabaseJobRole> jobRoles = jdbcTemplate.query("""
				SELECT id, name FROM job_role ORDER BY id
				""", (resultSet, row) -> new DatabaseJobRole(
				resultSet.getObject("id", UUID.class), resultSet.getString("name")));
		List<DatabaseReceipt> receipts = jdbcTemplate.query("""
				SELECT actor_id, idempotency_key, encode(request_fingerprint, 'hex') AS fingerprint,
				       preview_id, created_users, updated_users, created_job_roles, created_teams,
				       organisation_revision, created_at
				FROM user_import_confirmation_receipt
				ORDER BY actor_id, idempotency_key
				""", (resultSet, row) -> new DatabaseReceipt(
				resultSet.getObject("actor_id", UUID.class),
				resultSet.getObject("idempotency_key", UUID.class),
				resultSet.getString("fingerprint"),
				resultSet.getObject("preview_id", UUID.class),
				resultSet.getInt("created_users"),
				resultSet.getInt("updated_users"),
				resultSet.getInt("created_job_roles"),
				resultSet.getInt("created_teams"),
				resultSet.getLong("organisation_revision"),
				toInstant(resultSet.getTimestamp("created_at"))));
		return new DatabaseSnapshot(revision, users, roles, teams, jobRoles, receipts, jdbcTemplate.queryForList("SELECT * FROM org_position ORDER BY id"));
	}

	private void installFailingReceiptTrigger() {
		jdbcTemplate.execute("""
				CREATE OR REPLACE FUNCTION test_fail_user_import_receipt()
				RETURNS trigger AS $$
				BEGIN
				  RAISE EXCEPTION 'test receipt insertion failure';
				END;
				$$ LANGUAGE plpgsql
				""");
		jdbcTemplate.execute("""
				CREATE TRIGGER test_fail_user_import_receipt
				BEFORE INSERT ON user_import_confirmation_receipt
				FOR EACH ROW EXECUTE FUNCTION test_fail_user_import_receipt()
				""");
	}

	private void removeFailingReceiptTrigger() {
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_fail_user_import_receipt ON user_import_confirmation_receipt");
		jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_fail_user_import_receipt()");
	}

	private static Instant toInstant(Timestamp timestamp) {
		return timestamp.toInstant();
	}

	private static boolean causeContains(Throwable throwable, String expected) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getMessage() != null && current.getMessage().contains(expected)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	private static boolean hasCauseNamed(Throwable throwable, String expectedNamePart) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getClass().getSimpleName().contains(expectedNamePart)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	private PlannedPerson existing(User user, Long sourceRecord, TeamImportReference team,
			JobRoleImportReference role) {
		return new PlannedPerson(new UserImportReference.Existing(user.getId()), sourceRecord,
				user.getFullName(), user.getEmail(),
				positionRepository.findById(user.getPositionId()).orElseThrow().getManagerPositionId() == null ? null : new UserImportReference.Existing(ImportTestFixtures.positionId(positionRepository.findById(user.getPositionId()).orElseThrow().getManagerPositionId())),
				team, role, user.getSupplierName(), user.getRoles(), user.getOnboardingState());
	}

	private static PlannedPerson newUser(UserImportReference.Proposed reference, long sourceRecord, String fullName,
			UserImportReference manager, String supplierName) {
		return new PlannedPerson(reference, sourceRecord, fullName, reference.email(), manager, NEW_TEAM, NEW_ROLE,
				supplierName, Set.of(USER), PROFILE_PENDING);
	}

	private static UserImportPreviewSettings settings() {
		return new UserImportPreviewSettings(FirstRow.DATA,
				new UserImportMappings("{0}", "{0}", "{0}", null, null, null, null),
				ExistingEmailStrategy.REPLACE);
	}

	private static UserImportReference.Proposed proposed(String localPart) {
		return new UserImportReference.Proposed(email(localPart));
	}

	private static EmailAddress email(String localPart) {
		return EmailAddress.of(localPart + "@example.com");
	}

	private record ExistingOrganisation(User administrator, User replacement, Team team, JobRole role) {
	}

	private record DatabaseSnapshot(
			long revision,
			List<DatabaseUser> users,
			List<DatabaseUserRole> roles,
			List<DatabaseTeam> teams,
			List<DatabaseJobRole> jobRoles,
			List<DatabaseReceipt> receipts, List<java.util.Map<String, Object>> positions) {
	}

	private record DatabaseUser(
			UUID id,
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			String supplierName,
			String onboardingState,
			long rowVersion) {
	}

	private record DatabaseUserRole(UUID userId, String role) {
	}

	private record DatabaseTeam(UUID id, String name, String colour) {
	}

	private record DatabaseJobRole(UUID id, String name) {
	}

	private record DatabaseReceipt(
			UUID actorId,
			UUID idempotencyKey,
			String fingerprint,
			UUID previewId,
			int createdUsers,
			int updatedUsers,
			int createdJobRoles,
			int createdTeams,
			long organisationRevision,
			Instant createdAt) {
	}
}
