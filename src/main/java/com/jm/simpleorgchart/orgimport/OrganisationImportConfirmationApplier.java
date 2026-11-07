package com.jm.simpleorgchart.orgimport;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class OrganisationImportConfirmationApplier {

	private final OrganisationWriteGuard guard;
	private final OrganisationImportConfirmationReceiptRepository receipts;
	private final UserRepository users;
	private final TeamRepository teams;
	private final JobRoleRepository roles;
	private final OrganisationDataSnapshotReader snapshots;
	private final EntityManager entityManager;
	private final Clock clock;
	private final OrganisationImportProposalIntegrityValidator integrity = new OrganisationImportProposalIntegrityValidator();
	private final AppliedOrganisationImportValidator applied = new AppliedOrganisationImportValidator();

	public OrganisationImportConfirmationApplier(OrganisationWriteGuard guard,
			OrganisationImportConfirmationReceiptRepository receipts, UserRepository users, TeamRepository teams,
			JobRoleRepository roles, OrganisationDataSnapshotReader snapshots, EntityManager entityManager, Clock clock) {
		this.guard = guard;
		this.receipts = receipts;
		this.users = users;
		this.teams = teams;
		this.roles = roles;
		this.snapshots = snapshots;
		this.entityManager = entityManager;
		this.clock = clock;
	}

	@Transactional
	public OrganisationImportConfirmationOutcome confirm(OrganisationImportConfirmationCommand command) {
		var write = guard.lock();
		var preview = command.preview();
		if (!command.fingerprint().equals(OrganisationImportConfirmationFingerprint.from(preview.id(), command.ifMatch()))) {
			throw new OrganisationImportConfirmationPreconditionException();
		}
		var prior = receipts.findById(new OrganisationImportConfirmationReceiptId(command.actorId(), command.idempotencyKey().value()));
		if (prior.isPresent()) {
			if (!prior.get().matches(command.fingerprint())) throw new OrganisationImportIdempotencyKeyReusedException();
			return new OrganisationImportConfirmationOutcome(prior.get().result(), false);
		}
		if (receipts.findByPreviewId(preview.id()).isPresent() || preview.confirmed()) throw new OrganisationImportAlreadyConfirmedException();
		if (!command.actorId().equals(preview.actorId()) || preview.snapshot().organisationRevision() != write.currentRevision()
				|| !command.ifMatch().value().equals(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(preview, write.currentRevision())))) {
			throw new OrganisationImportConfirmationPreconditionException();
		}
		if (!(preview.evaluation() instanceof OrganisationImportEvaluation.Accepted accepted)) throw new OrganisationImportPreviewNotConfirmableException();
		var proposal = accepted.proposal();
		if (!proposal.actorId().equals(command.actorId()) || !proposal.baseline().equals(preview.snapshot())
				|| !snapshots.read().equals(proposal.baseline())) throw new OrganisationImportConfirmationPreconditionException();
		integrity.validate(proposal);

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
		var peopleIds = new HashMap<OrganisationImportReference, UUID>();
		var created = new HashMap<OrganisationImportReference, User>();
		for (var proposed : proposal.newPeople()) {
			var user = users.save(User.create(proposed.fullName(), proposed.email(), null,
				resolve(proposed.team(), teamIds), role(proposed.jobRole(), roleIds), proposed.supplierName(), proposed.roles()));
			created.put(proposed.reference(), user);
			peopleIds.put(proposed.reference(), user.getId());
		}
		entityManager.flush();
		for (var proposed : proposal.newPeople()) {
			if (proposed.manager() != null) replace(created.get(proposed.reference()), proposed, peopleIds, teamIds, roleIds);
		}
		int updated = 0;
		for (var proposed : proposal.replacements()) {
			var user = users.findById(resolve(proposed.reference(), peopleIds)).orElseThrow();
			if (!user.hasEffectiveDetails(proposed.fullName(), proposed.email(), resolve(proposed.manager(), peopleIds),
					resolve(proposed.team(), teamIds), role(proposed.jobRole(), roleIds), proposed.supplierName(), proposed.roles())) {
				replace(user, proposed, peopleIds, teamIds, roleIds);
				updated++;
			}
		}
		entityManager.flush();
		// Refresh from the database, so triggers and persisted normalization cannot hide in the first-level cache.
		users.findAllForImportSnapshot().forEach(entityManager::refresh);
		teams.findAllByOrderByIdAsc().forEach(entityManager::refresh);
		roles.findAllByOrderByIdAsc().forEach(entityManager::refresh);
		var references = new AppliedOrganisationImportValidator.AppliedReferences(peopleIds, teamIds, roleIds);
		applied.validate(proposal, references, snapshots.read().snapshot());
		int createdPeople = proposal.newPeople().size();
		int createdTeams = proposal.newTeams().size();
		int recolouredTeams = proposal.teamColourUpdates().size();
		int createdRoles = proposal.newJobRoles().size();
		if (createdPeople + updated + createdTeams + recolouredTeams + createdRoles > 0) write.markChanged();
		entityManager.flush();
		var result = new OrganisationImportConfirmationResult(preview.id(), createdPeople, updated,
				createdTeams, recolouredTeams, createdRoles, write.currentRevision());
		var receipt = receipts.saveAndFlush(OrganisationImportConfirmationReceipt.create(command.actorId(),
				command.idempotencyKey(), command.fingerprint(), result, Instant.now(clock)));
		return new OrganisationImportConfirmationOutcome(receipt.result(), true);
	}

	private void replace(User user, ProposedOrganisationPerson person, Map<OrganisationImportReference, UUID> people,
			Map<OrganisationImportReference, UUID> teams, Map<OrganisationImportReference, UUID> roles) {
		user.replaceDetails(person.fullName(), person.email(), resolve(person.manager(), people), resolve(person.team(), teams),
				role(person.jobRole(), roles), person.supplierName(), person.roles());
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
