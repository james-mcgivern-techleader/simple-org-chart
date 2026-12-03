package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.history.ImportHistoryRecorder;
import com.jm.simpleorgchart.history.ImportHistorySummary;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class UserImportConfirmationApplier {

	private final DirectorySearchRefreshService searchRefresh;

	private final OrganisationWriteGuard organisationWriteGuard;
	private final UserImportConfirmationReceiptRepository receiptRepository;
	private final UserRepository userRepository;
	private final PositionRepository positionRepository;
	private final TeamRepository teamRepository;
	private final JobRoleRepository jobRoleRepository;
	private final EntityManager entityManager;
	private final Clock clock;
	private final ImportHistoryRecorder history;
	private final OrganisationChangeContextFactory contexts;
	private final UserImportProposalIntegrityValidator integrityValidator =
			new UserImportProposalIntegrityValidator();
	private final AppliedUserImportValidator appliedValidator = new AppliedUserImportValidator();

	public UserImportConfirmationApplier(
			OrganisationWriteGuard organisationWriteGuard,
			UserImportConfirmationReceiptRepository receiptRepository,
			UserRepository userRepository,
			PositionRepository positionRepository,
			TeamRepository teamRepository,
			JobRoleRepository jobRoleRepository,
			EntityManager entityManager,
			Clock clock,
			DirectorySearchRefreshService searchRefresh, ImportHistoryRecorder history, OrganisationChangeContextFactory contexts) {
		this.history=history;this.contexts=contexts;
		this.searchRefresh = searchRefresh;
		this.organisationWriteGuard = organisationWriteGuard;
		this.receiptRepository = receiptRepository;
		this.userRepository = userRepository;
		this.positionRepository = positionRepository;
		this.teamRepository = teamRepository;
		this.jobRoleRepository = jobRoleRepository;
		this.entityManager = entityManager;
		this.clock = clock;
	}

	@Transactional
	public ImportConfirmationOutcome<UserImportConfirmationResult> confirm(UserImportConfirmationCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock();
		ConfirmationReceiptId receiptId = new ConfirmationReceiptId(
				command.actorId(), command.idempotencyKey().value());
		Optional<UserImportConfirmationReceipt> existingReceipt = receiptRepository.findById(receiptId);
		if (existingReceipt.isPresent()) {
			UserImportConfirmationReceipt receipt = existingReceipt.orElseThrow();
			if (receipt.matches(command.fingerprint())) {
				return new ImportConfirmationOutcome<>(receipt.result(), false);
			}
			throw ImportProtocolException.of(ImportType.USERS, ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED);
		}
		if (receiptRepository.findByPreviewId(command.preview().id()).isPresent()) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}

		long lockedRevision = write.currentRevision();
		validatePreconditions(command, lockedRevision);
		UserImportProposal proposal = command.preview().proposal()
				.orElseThrow(InvalidUserImportProposalException::new);
		integrityValidator.validate(proposal);
		validateBaseline(proposal);
		var context=contexts.csvUserImport(command.actorId(),command.idempotencyKey().value(),command.preview().id(),command.idempotencyKey().value())
				.withImportSummary(new ImportHistorySummary(command.preview().parsedRowCount(),proposal.newUsers().size(),proposal.replacements().size(),proposal.newTeams().size(),0,
						proposal.newJobRoles().size(),(int)proposal.organisation().positions().stream().filter(p->p.reference() instanceof PositionImportReference.Proposed).count(),
						(int)proposal.organisation().positions().stream().filter(p->p.reference() instanceof PositionImportReference.Existing && p.sourceRecord()!=null).count()));
		write=organisationWriteGuard.lock(context);
		var before=history.capture();

		Set<UUID> searchPositions = new HashSet<>();
		Set<UserImportReference> replacedPeople = proposal.replacements().stream().map(ProposedUser::reference).collect(java.util.stream.Collectors.toSet());
		userRepository.findAllForImportSnapshot().stream()
			.filter(u -> replacedPeople.contains(new UserImportReference.Existing(u.getId())))
			.map(User::getPositionId).filter(Objects::nonNull).forEach(searchPositions::add);
		Map<TeamImportReference, UUID> teamIds = createTeams(proposal);
		Map<JobRoleImportReference, JobRole> jobRoles = createJobRoles(proposal);
		Map<PositionImportReference, Position> positions = createPositionsWithoutManagers(proposal, teamIds, jobRoles);
		entityManager.flush();
		Set<PositionImportReference> changedPositions = applyPositions(proposal, positions, teamIds, jobRoles);
		entityManager.flush();
		Map<UserImportReference, User> createdUsers = createUsers(proposal, positions);
		int updatedUsers = applyReplacements(proposal, positions, changedPositions);
		entityManager.flush();

		Map<UserImportReference, UUID> userIds = new HashMap<>();
		createdUsers.forEach((reference, user) -> userIds.put(reference, user.getId()));
		Map<JobRoleImportReference, UUID> jobRoleIds = new HashMap<>();
		jobRoles.forEach((reference, jobRole) -> {
			if (reference instanceof JobRoleImportReference.Proposed) {
				jobRoleIds.put(reference, jobRole.getId());
			}
		});
		Map<PositionImportReference, UUID> positionIds = new HashMap<>();
		positions.forEach((reference, position) -> positionIds.put(reference, position.getId()));
		AppliedUserImportReferences references = new AppliedUserImportReferences(userIds, positionIds, teamIds, jobRoleIds);
		List<User> appliedUsers = userRepository.findAllForImportSnapshot();
		List<Position> appliedPositions = positionRepository.findAllByOrderByIdAsc();
		// Flush does not reload trigger changes, including collateral changes to retained vacancies.
		// Refresh these aggregates only: the write guard's revision entity must remain managed.
		appliedUsers.forEach(entityManager::refresh);
		appliedPositions.forEach(entityManager::refresh);
		UserImportSnapshot actual = UserImportSnapshotProjector.project(
				appliedUsers,
				appliedPositions,
				teamRepository.findAllByOrderByIdAsc(),
				jobRoleRepository.findAllByOrderByIdAsc());
		appliedValidator.validate(proposal, references, actual);

		int createdUserCount = proposal.newUsers().size();
		int createdJobRoles = proposal.newJobRoles().size();
		int createdTeams = proposal.newTeams().size();
		if (createdUserCount != 0 || updatedUsers != 0 || createdJobRoles != 0 || createdTeams != 0) {
			changedPositions.stream().map(ref -> resolvePositionId(ref, positions)).forEach(searchPositions::add);
			createdUsers.values().stream().map(User::getPositionId).forEach(searchPositions::add);
			proposal.replacements().stream().map(p -> resolvePositionId(p.position(), positions)).filter(Objects::nonNull).forEach(searchPositions::add);
			searchRefresh.refreshPositions(searchPositions);
		}
		entityManager.flush();
		history.record(write,before);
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
		return new ImportConfirmationOutcome<>(receipt.result(), true);
	}

	private static void validatePreconditions(UserImportConfirmationCommand command, long lockedRevision) {
		StoredUserImportPreview preview = command.preview();
		if (!command.actorId().equals(preview.actorId())
				|| preview.capturedOrganisationRevision() != lockedRevision) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		StrongEtag expected = StrongEtag.parse(
				UserImportPreviewEtag.from(new UserImportPreviewView(preview, lockedRevision)));
		if (!expected.equals(command.ifMatch())) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.USERS, failure);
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

	private Map<PositionImportReference, Position> createPositionsWithoutManagers(UserImportProposal proposal,
			Map<TeamImportReference, UUID> teamIds, Map<JobRoleImportReference, JobRole> jobRoles) {
		Map<PositionImportReference, Position> positions = new HashMap<>();
		for (ProposedPosition proposed : proposal.organisation().positions()) {
			if (proposed.reference() instanceof PositionImportReference.Proposed) {
				Position position = positionRepository.save(Position.create(null, resolveTeamId(proposed.team(), teamIds),
						resolveJobRole(proposed.jobRole(), jobRoles)));
				positions.put(proposed.reference(), position);
			}
		}
		return positions;
	}

	private Set<PositionImportReference> applyPositions(UserImportProposal proposal,
			Map<PositionImportReference, Position> created, Map<TeamImportReference, UUID> teams,
			Map<JobRoleImportReference, JobRole> roles) {
		Set<PositionImportReference> changed = new HashSet<>();
		for (ProposedPosition proposed : proposal.organisation().positions()) {
			if (proposed.sourceRecord() == null) {
				continue;
			}
			Position position = proposed.reference() instanceof PositionImportReference.Existing existing
					? positionRepository.findById(existing.id()).orElseThrow(InvalidUserImportProposalException::new)
					: created.get(proposed.reference());
			UUID manager = resolvePositionId(proposed.manager(), created);
			UUID team = resolveTeamId(proposed.team(), teams);
			JobRole role = resolveJobRole(proposed.jobRole(), roles);
			if (proposed.reference() instanceof PositionImportReference.Proposed || !position.hasEffectiveDetails(manager, team, role)) {
				position.replaceDetails(manager, team, role);
				changed.add(proposed.reference());
			}
		}
		return changed;
	}

	private Map<UserImportReference, User> createUsers(UserImportProposal proposal, Map<PositionImportReference, Position> positions) {
		Map<UserImportReference, User> users = new HashMap<>();
		for (ProposedUser proposed : proposal.newUsers()) {
			User user = User.create(proposed.fullName(), proposed.email(), resolvePositionId(proposed.position(), positions),
					proposed.supplierName(), proposed.roles());
			users.put(proposed.reference(), userRepository.save(user));
		}
		return users;
	}

	private int applyReplacements(UserImportProposal proposal, Map<PositionImportReference, Position> positions,
			Set<PositionImportReference> changedPositions) {
		int changed = 0;
		for (ProposedUser proposed : proposal.replacements()) {
			UUID id = ((UserImportReference.Existing) proposed.reference()).id();
			User user = userRepository.findById(id).orElseThrow(InvalidUserImportProposalException::new);
			UUID position = resolvePositionId(proposed.position(), positions);
			boolean personChanged = !user.hasEffectiveDetails(proposed.fullName(), proposed.email(), position,
					proposed.supplierName(), proposed.roles());
			if (personChanged) {
				user.replaceDetails(proposed.fullName(), proposed.email(), position, proposed.supplierName(), proposed.roles());
			}
			if (personChanged || changedPositions.contains(proposed.position())) {
				changed++;
			}
		}
		return changed;
	}

	private static UUID resolvePositionId(PositionImportReference reference, Map<PositionImportReference, Position> created) {
		if (reference == null) {
			return null;
		}
		if (reference instanceof PositionImportReference.Existing existing) {
			return existing.id();
		}
		Position position = created.get(reference);
		if (position == null) {
			throw new InvalidUserImportProposalException();
		}
		return position.getId();
	}

	/** Validate persistent references and preserved assignments before the first mutation. */
	private void validateBaseline(UserImportProposal proposal) {
		Map<UUID, User> users = new HashMap<>();
		userRepository.findAllForImportSnapshot().forEach(u -> users.put(u.getId(), u));
		Map<UUID, Position> positions = new HashMap<>();
		positionRepository.findAllByOrderByIdAsc().forEach(p -> positions.put(p.getId(), p));
		Set<UUID> teamIds = teamRepository.findAllByOrderByIdAsc().stream().map(Team::getId).collect(java.util.stream.Collectors.toSet());
		Set<UUID> roleIds = jobRoleRepository.findAllByOrderByIdAsc().stream().map(JobRole::getId).collect(java.util.stream.Collectors.toSet());
		Set<UUID> seenUsers = new HashSet<>();
		Set<UUID> seenPositions = new HashSet<>();
		for (ProposedUser proposed : proposal.organisation().users()) {
			if (!(proposed.reference() instanceof UserImportReference.Existing existing)) {
				continue;
			}
			User user = users.get(existing.id());
			if (user == null) {
				throw new InvalidUserImportProposalException();
			}
			seenUsers.add(existing.id());
			PositionImportReference oldPosition = user.getPositionId() == null ? null : new PositionImportReference.Existing(user.getPositionId());
			if (oldPosition != null && !oldPosition.equals(proposed.position())) {
				throw new InvalidUserImportProposalException();
			}
			if (oldPosition == null && proposed.position() != null && !(proposed.position() instanceof PositionImportReference.Proposed)) {
				throw new InvalidUserImportProposalException();
			}
			if (proposed.sourceRecord() == null && (!Objects.equals(oldPosition, proposed.position())
					|| !user.hasEffectiveDetails(proposed.fullName(), proposed.email(), user.getPositionId(),
							proposed.supplierName(), proposed.roles())
					|| user.getOnboardingState() != proposed.onboardingState())) {
				throw new InvalidUserImportProposalException();
			}
		}
		for (ProposedPosition proposed : proposal.organisation().positions()) {
			if (proposed.team() instanceof TeamImportReference.Existing team && !teamIds.contains(team.id())) {
				throw new InvalidUserImportProposalException();
			}
			if (proposed.jobRole() instanceof JobRoleImportReference.Existing role && !roleIds.contains(role.id())) {
				throw new InvalidUserImportProposalException();
			}
			if (!(proposed.reference() instanceof PositionImportReference.Existing existing)) {
				continue;
			}
			Position position = positions.get(existing.id());
			if (position == null) {
				throw new InvalidUserImportProposalException();
			}
			seenPositions.add(existing.id());
			if (proposed.sourceRecord() == null) {
				PositionImportReference manager = position.getManagerPositionId() == null ? null : new PositionImportReference.Existing(position.getManagerPositionId());
				TeamImportReference team = position.getTeamId() == null ? null : new TeamImportReference.Existing(position.getTeamId());
				if (!Objects.equals(manager, proposed.manager()) || !Objects.equals(team, proposed.team())
						|| !new JobRoleImportReference.Existing(position.getJobRole().getId()).equals(proposed.jobRole())) {
					throw new InvalidUserImportProposalException();
				}
			}
		}
		if (!seenUsers.equals(users.keySet()) || !seenPositions.equals(positions.keySet())) {
			throw new InvalidUserImportProposalException();
		}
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
