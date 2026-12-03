package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.history.ImportHistoryRecorder;
import com.jm.simpleorgchart.history.ImportHistorySummary;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class OrganisationImportConfirmationApplier {

	private final DirectorySearchRefreshService searchRefresh;

	private final OrganisationWriteGuard guard;
	private final OrganisationImportConfirmationReceiptRepository receipts;
	private final UserRepository users;
	private final PositionRepository positions;
	private final TeamRepository teams;
	private final JobRoleRepository roles;
	private final OrganisationDataSnapshotReader snapshots;
	private final EntityManager entityManager;
	private final Clock clock;
	private final ImportHistoryRecorder history;
	private final OrganisationChangeContextFactory contexts;
	private final OrganisationImportProposalIntegrityValidator integrity = new OrganisationImportProposalIntegrityValidator();
	private final AppliedOrganisationImportValidator applied = new AppliedOrganisationImportValidator();

	public OrganisationImportConfirmationApplier(OrganisationWriteGuard guard,
			OrganisationImportConfirmationReceiptRepository receipts, UserRepository users, TeamRepository teams,
			JobRoleRepository roles, PositionRepository positions, OrganisationDataSnapshotReader snapshots, EntityManager entityManager, Clock clock,
			DirectorySearchRefreshService searchRefresh, ImportHistoryRecorder history, OrganisationChangeContextFactory contexts) {
		this.history=history;this.contexts=contexts;
		this.searchRefresh = searchRefresh;
		this.guard = guard;
		this.receipts = receipts;
		this.users = users;
		this.teams = teams;
		this.roles = roles;
		this.positions = positions;
		this.snapshots = snapshots;
		this.entityManager = entityManager;
		this.clock = clock;
	}

	@Transactional
	public ImportConfirmationOutcome<OrganisationImportConfirmationResult> confirm(OrganisationImportConfirmationCommand command) {
		var write = guard.lock();
		var preview = command.preview();
		if (!command.fingerprint().equals(ConfirmationFingerprint.from(preview.id(), command.ifMatch()))) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		var prior = receipts.findById(new ConfirmationReceiptId(command.actorId(), command.idempotencyKey().value()));
		if (prior.isPresent()) {
			if (!prior.get().matches(command.fingerprint())) {
				throw ImportProtocolException.of(ImportType.ORGANISATION, ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED);
			}
			return new ImportConfirmationOutcome<>(prior.get().result(), false);
		}
		if (receipts.findByPreviewId(preview.id()).isPresent() || preview.confirmed()) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
		if (!command.actorId().equals(preview.actorId()) || preview.snapshot().organisationRevision() != write.currentRevision()
				|| !command.ifMatch().value().equals(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(preview, write.currentRevision())))) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		if (!(preview.evaluation() instanceof OrganisationImportEvaluation.Accepted accepted)) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
		var proposal = accepted.proposal();
		if (!proposal.actorId().equals(command.actorId()) || !proposal.baseline().equals(preview.snapshot())
				|| !snapshots.read().equals(proposal.baseline())) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		integrity.validate(proposal);
		// The independent invariant check is necessary but cannot prove that a coherent effect was reviewed.
		var evaluated = new OrganisationImportEngine().evaluate(command.actorId(), preview.document(),
				preview.existingEmailStrategy(), preview.teamColourDecisions(), preview.snapshot());
		if (!accepted.equals(evaluated)) throw new IllegalStateException("Organisation import proposal is invalid");
		if (proposal.newTeams().isEmpty() && proposal.teamColourUpdates().isEmpty() && proposal.newJobRoles().isEmpty()
				&& proposal.newPeople().isEmpty() && proposal.replacements().isEmpty()
				&& proposal.newPositions().isEmpty() && proposal.updatedPositions().isEmpty()) {
			// A validated no-op performs no mutations or history capture. Still validate a fresh persisted
			// snapshot under the write lock and persist the normal idempotent confirmation receipt.
			applied.validate(proposal,new AppliedOrganisationImportValidator.AppliedReferences(Map.of(),Map.of(),Map.of()),snapshots.read().snapshot());
			var result=new OrganisationImportConfirmationResult(preview.id(),0,0,0,0,0,0,0,
					(int)proposal.expectedState().positions().stream().filter(p->p.occupant()==null).count(),write.currentRevision());
			var receipt=receipts.saveAndFlush(OrganisationImportConfirmationReceipt.create(command.actorId(),command.idempotencyKey(),command.fingerprint(),result,Instant.now(clock)));
			return new ImportConfirmationOutcome<>(receipt.result(),true);
		}
		var context=contexts.organisationJsonImport(command.actorId(),command.idempotencyKey().value(),preview.id(),command.idempotencyKey().value())
				.withImportSummary(new ImportHistorySummary(preview.document().people().size(),proposal.newPeople().size(),proposal.replacements().size(),proposal.newTeams().size(),
						proposal.teamColourUpdates().size(),proposal.newJobRoles().size(),proposal.newPositions().size(),proposal.updatedPositions().size()));
		write=guard.lock(context);
		var before=history.capture();

		var searchPositions = new java.util.HashSet<UUID>();
		var searchPeople = new java.util.HashSet<UUID>();
		var teamIds = new HashMap<OrganisationImportReference, UUID>();
		for (var proposed : proposal.newTeams()) {
			teamIds.put(proposed.reference(), teams.save(Team.create(proposed.name(), proposed.colour())).getId());
		}
		var roleIds = new HashMap<OrganisationImportReference, UUID>();
		for (var proposed : proposal.newJobRoles()) {
			roleIds.put(proposed.reference(), roles.save(JobRole.create(proposed.name())).getId());
		}
		for (var proposed : proposal.teamColourUpdates()) {
			var team = teams.findById(resolve(proposed.reference(), teamIds)).orElseThrow();
			team.updateDetails(team.getName(), proposed.colour());
		}
		entityManager.flush();
		// All supplied UUIDs exist before forward manager references are written.
		var positionEntities = new HashMap<UUID, Position>();
		positions.findAllByOrderByIdAsc().forEach(p -> positionEntities.put(p.getId(), p));
		for (var proposed : proposal.newPositions()) {
			var position = Position.imported(proposed.id(), null, resolve(proposed.team(), teamIds), role(proposed.jobRole(), roleIds));
			entityManager.persist(position);
			positionEntities.put(position.getId(), position);
		}
		entityManager.flush();
		for (var proposed : proposal.expectedState().positions()) {
			var position = positionEntities.get(proposed.id());
			if (!position.hasEffectiveDetails(proposed.managerPositionId(), resolve(proposed.team(), teamIds), role(proposed.jobRole(), roleIds))) {
				searchPositions.add(position.getId());
				position.replaceDetails(proposed.managerPositionId(), resolve(proposed.team(), teamIds), role(proposed.jobRole(), roleIds));
			}
		}
		entityManager.flush();
		var assignments = new HashMap<OrganisationImportReference, UUID>();
		proposal.expectedState().positions().stream().filter(p -> p.occupant() != null).forEach(p -> assignments.put(p.occupant(), p.id()));
		var peopleIds = new HashMap<OrganisationImportReference, UUID>();
		// Only this complete, independently validated batch may defer uniqueness. Complete users never become positionless.
		entityManager.createNativeQuery("SET CONSTRAINTS ux_app_user_position_id DEFERRED").executeUpdate();
		for (var proposed : proposal.newPeople()) {
			var user = users.save(User.create(proposed.fullName(), proposed.email(), assignments.get(proposed.reference()),
				proposed.supplierName(), proposed.roles()));
			peopleIds.put(proposed.reference(), user.getId());
			searchPeople.add(user.getId());
			searchPositions.add(user.getPositionId());
		}
		var existingUsers = new HashMap<UUID, User>();
		users.findAllForImportSnapshot().forEach(u -> existingUsers.put(u.getId(), u));
		for (var proposed : proposal.expectedState().people()) {
			if (!(proposed.reference() instanceof OrganisationImportReference.Existing ref)) continue;
			var user = existingUsers.get(ref.id());
			UUID assignment = assignments.get(proposed.reference());
			if (!java.util.Objects.equals(user.getPositionId(), assignment)) {
				searchPeople.add(user.getId());
				if (user.getPositionId() != null) searchPositions.add(user.getPositionId());
				if (assignment != null) searchPositions.add(assignment);
				if (assignment == null) user.vacateProvisionedPosition();
				else user.assignPosition(assignment);
			}
		}
		for (var proposed : proposal.replacements()) {
			var user = existingUsers.get(((OrganisationImportReference.Existing) proposed.reference()).id());
			user.replacePersonDetails(proposed.fullName(), proposed.email(), proposed.supplierName(), proposed.roles());
			searchPeople.add(user.getId());
			if (user.getPositionId() != null) searchPositions.add(user.getPositionId());
		}
		int updated = proposal.replacements().size();
		entityManager.flush();
		entityManager.createNativeQuery("SET CONSTRAINTS ux_app_user_position_id IMMEDIATE").executeUpdate();
		// Evict only data aggregates, then bulk reread persisted values. Keep the locked revision entity managed.
		positionEntities.values().forEach(entityManager::detach);
		users.findAllForImportSnapshot().forEach(entityManager::detach);
		teams.findAllByOrderByIdAsc().forEach(entityManager::detach);
		roles.findAllByOrderByIdAsc().forEach(entityManager::detach);
		var references = new AppliedOrganisationImportValidator.AppliedReferences(peopleIds, teamIds, roleIds);
		applied.validate(proposal, references, snapshots.read().snapshot());
		int createdPeople = proposal.newPeople().size();
		int createdTeams = proposal.newTeams().size();
		int recolouredTeams = proposal.teamColourUpdates().size();
		int createdRoles = proposal.newJobRoles().size();
		entityManager.flush();
		searchRefresh.refreshPeople(searchPeople);
		searchRefresh.refreshPositions(searchPositions);
		history.record(write,before);
		var result = new OrganisationImportConfirmationResult(preview.id(), createdPeople, updated,
				createdTeams, recolouredTeams, createdRoles, proposal.newPositions().size(), proposal.updatedPositions().size(),
				(int) proposal.expectedState().positions().stream().filter(p -> p.occupant() == null).count(), write.currentRevision());
		var receipt = receipts.saveAndFlush(OrganisationImportConfirmationReceipt.create(command.actorId(),
				command.idempotencyKey(), command.fingerprint(), result, Instant.now(clock)));
		return new ImportConfirmationOutcome<>(receipt.result(), true);
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.ORGANISATION, failure);
	}

	private JobRole role(OrganisationImportReference reference, Map<OrganisationImportReference, UUID> ids) {
		return roles.findById(resolve(reference, ids)).orElseThrow();
	}

	private static UUID resolve(OrganisationImportReference reference, Map<OrganisationImportReference, UUID> ids) {
		if (reference == null) return null;
		if (reference instanceof OrganisationImportReference.Existing existing) return existing.id();
		UUID id = ids.get(reference);
		if (id == null) throw new IllegalStateException("Organisation import reference is invalid");
		return id;
	}
}
