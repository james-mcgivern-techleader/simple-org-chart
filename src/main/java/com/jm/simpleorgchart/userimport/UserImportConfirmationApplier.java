package com.jm.simpleorgchart.userimport;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class UserImportConfirmationApplier {

	private final OrganisationWriteGuard organisationWriteGuard;
	private final UserImportConfirmationReceiptRepository receiptRepository;
	private final UserRepository userRepository;
	private final TeamRepository teamRepository;
	private final JobRoleRepository jobRoleRepository;
	private final EntityManager entityManager;
	private final Clock clock;
	private final UserImportProposalIntegrityValidator integrityValidator =
			new UserImportProposalIntegrityValidator();
	private final AppliedUserImportValidator appliedValidator = new AppliedUserImportValidator();

	public UserImportConfirmationApplier(
			OrganisationWriteGuard organisationWriteGuard,
			UserImportConfirmationReceiptRepository receiptRepository,
			UserRepository userRepository,
			TeamRepository teamRepository,
			JobRoleRepository jobRoleRepository,
			EntityManager entityManager,
			Clock clock) {
		this.organisationWriteGuard = organisationWriteGuard;
		this.receiptRepository = receiptRepository;
		this.userRepository = userRepository;
		this.teamRepository = teamRepository;
		this.jobRoleRepository = jobRoleRepository;
		this.entityManager = entityManager;
		this.clock = clock;
	}

	@Transactional
	public UserImportConfirmationOutcome confirm(UserImportConfirmationCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock();
		UserImportConfirmationReceiptId receiptId = new UserImportConfirmationReceiptId(
				command.actorId(), command.idempotencyKey().value());
		Optional<UserImportConfirmationReceipt> existingReceipt = receiptRepository.findById(receiptId);
		if (existingReceipt.isPresent()) {
			UserImportConfirmationReceipt receipt = existingReceipt.orElseThrow();
			if (receipt.matches(command.fingerprint())) {
				return new UserImportConfirmationOutcome(receipt.result(), false);
			}
			throw new UserImportIdempotencyKeyReusedException();
		}
		if (receiptRepository.findByPreviewId(command.preview().id()).isPresent()) {
			throw new UserImportAlreadyConfirmedException();
		}

		long lockedRevision = write.currentRevision();
		validatePreconditions(command, lockedRevision);
		UserImportProposal proposal = command.preview().proposal()
				.orElseThrow(InvalidUserImportProposalException::new);
		integrityValidator.validate(proposal);

		Map<TeamImportReference, UUID> teamIds = createTeams(proposal);
		Map<JobRoleImportReference, JobRole> jobRoles = createJobRoles(proposal);
		Map<UserImportReference, User> createdUsers = createUsersWithoutManagers(proposal, teamIds, jobRoles);
		entityManager.flush();

		int updatedUsers = applyReplacements(proposal, createdUsers, teamIds, jobRoles);
		applyCreatedUserManagers(proposal, createdUsers, teamIds, jobRoles);
		entityManager.flush();

		Map<UserImportReference, UUID> userIds = new HashMap<>();
		createdUsers.forEach((reference, user) -> userIds.put(reference, user.getId()));
		Map<JobRoleImportReference, UUID> jobRoleIds = new HashMap<>();
		jobRoles.forEach((reference, jobRole) -> {
			if (reference instanceof JobRoleImportReference.Proposed) {
				jobRoleIds.put(reference, jobRole.getId());
			}
		});
		AppliedUserImportReferences references = new AppliedUserImportReferences(userIds, teamIds, jobRoleIds);
		UserImportSnapshot actual = UserImportSnapshotProjector.project(
				userRepository.findAllForImportSnapshot(),
				teamRepository.findAllByOrderByIdAsc(),
				jobRoleRepository.findAllByOrderByIdAsc());
		appliedValidator.validate(proposal, references, actual);

		int createdUserCount = proposal.newUsers().size();
		int createdJobRoles = proposal.newJobRoles().size();
		int createdTeams = proposal.newTeams().size();
		if (createdUserCount != 0 || updatedUsers != 0 || createdJobRoles != 0 || createdTeams != 0) {
			write.markChanged();
		}
		entityManager.flush();
		UserImportConfirmationResult result = new UserImportConfirmationResult(
				command.preview().id(),
				createdUserCount,
				updatedUsers,
				createdJobRoles,
				createdTeams,
				write.currentRevision());
		UserImportConfirmationReceipt receipt = receiptRepository.saveAndFlush(
				UserImportConfirmationReceipt.create(command.actorId(), command.idempotencyKey(),
						command.fingerprint(), result, Instant.now(clock)));
		return new UserImportConfirmationOutcome(receipt.result(), true);
	}

	private static void validatePreconditions(UserImportConfirmationCommand command, long lockedRevision) {
		StoredUserImportPreview preview = command.preview();
		if (!command.actorId().equals(preview.actorId())
				|| preview.capturedOrganisationRevision() == null
				|| preview.capturedOrganisationRevision() != lockedRevision) {
			throw new UserImportConfirmationPreconditionException();
		}
		UserImportStrongEtag expected = UserImportStrongEtag.parse(
				UserImportPreviewEtag.from(new UserImportPreviewView(preview, lockedRevision)));
		if (!expected.equals(command.ifMatch())) {
			throw new UserImportConfirmationPreconditionException();
		}
	}

	private Map<TeamImportReference, UUID> createTeams(UserImportProposal proposal) {
		Map<TeamImportReference, UUID> ids = new HashMap<>();
		for (ProposedTeam proposed : proposal.newTeams()) {
			Team team = teamRepository.save(Team.create(proposed.name(), proposed.colour()));
			ids.put(proposed.reference(), team.getId());
		}
		return ids;
	}

	private Map<JobRoleImportReference, JobRole> createJobRoles(UserImportProposal proposal) {
		Map<JobRoleImportReference, JobRole> roles = new HashMap<>();
		for (ProposedJobRole proposed : proposal.newJobRoles()) {
			roles.put(proposed.reference(), jobRoleRepository.save(JobRole.create(proposed.name())));
		}
		return roles;
	}

	private Map<UserImportReference, User> createUsersWithoutManagers(
			UserImportProposal proposal,
			Map<TeamImportReference, UUID> teamIds,
			Map<JobRoleImportReference, JobRole> jobRoles) {
		Map<UserImportReference, User> users = new HashMap<>();
		for (ProposedUser proposed : proposal.newUsers()) {
			User user = User.create(
					proposed.fullName(),
					proposed.email(),
					null,
					resolveTeamId(proposed.team(), teamIds),
					resolveJobRole(proposed.jobRole(), jobRoles),
					proposed.supplierName(),
					proposed.roles());
			User persisted = userRepository.save(user);
			users.put(proposed.reference(), persisted);
		}
		return users;
	}

	private int applyReplacements(
			UserImportProposal proposal,
			Map<UserImportReference, User> createdUsers,
			Map<TeamImportReference, UUID> teamIds,
			Map<JobRoleImportReference, JobRole> jobRoles) {
		int changed = 0;
		for (ProposedUser proposed : proposal.replacements()) {
			UUID id = ((UserImportReference.Existing) proposed.reference()).id();
			User user = userRepository.findById(id).orElseThrow(InvalidUserImportProposalException::new);
			UUID managerId = resolveUserId(proposed.manager(), createdUsers);
			UUID teamId = resolveTeamId(proposed.team(), teamIds);
			JobRole jobRole = resolveJobRole(proposed.jobRole(), jobRoles);
			if (user.hasEffectiveDetails(proposed.fullName(), proposed.email(), managerId, teamId, jobRole,
					proposed.supplierName(), proposed.roles())) {
				continue;
			}
			user.replaceDetails(proposed.fullName(), proposed.email(), managerId, teamId, jobRole,
					proposed.supplierName(), proposed.roles());
			changed++;
		}
		return changed;
	}

	private void applyCreatedUserManagers(
			UserImportProposal proposal,
			Map<UserImportReference, User> createdUsers,
			Map<TeamImportReference, UUID> teamIds,
			Map<JobRoleImportReference, JobRole> jobRoles) {
		for (ProposedUser proposed : proposal.newUsers()) {
			if (proposed.manager() == null) {
				continue;
			}
			User user = createdUsers.get(proposed.reference());
			user.replaceDetails(
					proposed.fullName(),
					proposed.email(),
					resolveUserId(proposed.manager(), createdUsers),
					resolveTeamId(proposed.team(), teamIds),
					resolveJobRole(proposed.jobRole(), jobRoles),
					proposed.supplierName(),
					proposed.roles());
		}
	}

	private UUID resolveUserId(UserImportReference reference, Map<UserImportReference, User> createdUsers) {
		if (reference == null) {
			return null;
		}
		if (reference instanceof UserImportReference.Existing existing) {
			return existing.id();
		}
		User user = createdUsers.get(reference);
		if (user == null) {
			throw new InvalidUserImportProposalException();
		}
		return user.getId();
	}

	private UUID resolveTeamId(TeamImportReference reference, Map<TeamImportReference, UUID> teamIds) {
		if (reference == null) {
			return null;
		}
		if (reference instanceof TeamImportReference.Existing existing) {
			return existing.id();
		}
		UUID id = teamIds.get(reference);
		if (id == null) {
			throw new InvalidUserImportProposalException();
		}
		return id;
	}

	private JobRole resolveJobRole(JobRoleImportReference reference,
			Map<JobRoleImportReference, JobRole> jobRoles) {
		if (reference instanceof JobRoleImportReference.Existing existing) {
			return jobRoleRepository.findById(existing.id())
					.orElseThrow(InvalidUserImportProposalException::new);
		}
		JobRole jobRole = jobRoles.get(reference);
		if (jobRole == null) {
			throw new InvalidUserImportProposalException();
		}
		return jobRole;
	}
}
