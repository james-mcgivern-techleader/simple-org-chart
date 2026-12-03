package com.jm.simpleorgchart.position;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;
import java.util.Objects;
import com.jm.simpleorgchart.history.OrganisationChangeContext;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.event.PositionHistoryEvent;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.api.DatabaseConstraint;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

@Service
@Transactional(readOnly = true)
public class PositionService {

	private final DirectorySearchRefreshService searchRefresh;

	private final PositionRepository repository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;
	private final PositionReportingLineValidator reportingLineValidator;
	private final OrganisationWriteGuard organisationWriteGuard;
	private final UserRepository userRepository;

	public PositionService(
			PositionRepository repository,
			TeamService teamService,
			JobRoleService jobRoleService,
			PositionReportingLineValidator reportingLineValidator,
			OrganisationWriteGuard organisationWriteGuard,
			UserRepository userRepository,
			DirectorySearchRefreshService searchRefresh) {
		this.searchRefresh = searchRefresh;
		this.repository = repository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
		this.reportingLineValidator = reportingLineValidator;
		this.organisationWriteGuard = organisationWriteGuard;
		this.userRepository = userRepository;
	}

	@Transactional
	public Position createDuringSetup(UUID owner, PositionCommand command) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock();
		organisationWrite.requireSetupOwner(owner,com.jm.simpleorgchart.setup.SetupStep.PROFILE);
		JobRole jobRole = validateReferences(command);
		Position position = Position.create(command.managerPositionId(), command.teamId(), jobRole);
		reportingLineValidator.validate(position.getId(), command.managerPositionId());
		Position saved = repository.save(position);
		return saved;
	}

	@Transactional
	public Position create(OrganisationChangeContext context, PositionCommand command) {
		var write = organisationWriteGuard.lock(context);
		JobRole jobRole = validateReferences(command);
		Position position = Position.create(command.managerPositionId(), command.teamId(), jobRole);
		reportingLineValidator.validate(position.getId(), command.managerPositionId());
		Position saved = repository.save(position);
		repository.flush();
		write.record(new PositionHistoryEvent.Created(snapshot(saved), labels(saved)));
		return saved;
	}

	@Transactional
	public Position createImported(OrganisationChangeContext context, UUID id, PositionCommand command) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock(context);
		JobRole jobRole = validateReferences(command);
		reportingLineValidator.validate(id, command.managerPositionId());
		Position saved = repository.save(Position.imported(
				id, command.managerPositionId(), command.teamId(), jobRole));
		repository.flush();
		searchRefresh.refreshPosition(saved.getId());
		organisationWrite.record(new PositionHistoryEvent.Created(snapshot(saved), labels(saved)));
		return saved;
	}

	public Position get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new PositionNotFoundException(id));
	}

	public List<Position> list() {
		return repository.findAllByOrderByIdAsc();
	}

	public List<PositionListItem> listWithOccupants() {
		return repository.findAllWithOccupantOrderById().stream()
				.map(projection -> new PositionListItem(
						projection.getId(),
						projection.getManagerPositionId(),
						projection.getTeamId(),
						projection.getJobRoleId(),
						occupant(projection)))
				.toList();
	}

	public Optional<User> findOccupant(UUID positionId) {
		return userRepository.findByPositionId(positionId);
	}

	@Transactional
	public Position replaceDuringSetup(UUID owner, UUID id, PositionCommand command) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock();
		organisationWrite.requireSetupOwner(owner,com.jm.simpleorgchart.setup.SetupStep.PROFILE);
		Position position = get(id);
		JobRole jobRole = validateReferences(command);
		reportingLineValidator.validate(id, command.managerPositionId());
		if (position.hasEffectiveDetails(command.managerPositionId(), command.teamId(), jobRole)) {
			return position;
		}
		position.replaceDetails(command.managerPositionId(), command.teamId(), jobRole);
		searchRefresh.refreshPosition(id);
		return position;
	}

	@Transactional
	public Position replace(OrganisationChangeContext context, UUID id, PositionCommand command) {
		var write = organisationWriteGuard.lock(context);
		Position position = get(id);
		JobRole jobRole = validateReferences(command);
		reportingLineValidator.validate(id, command.managerPositionId());
		if (position.hasEffectiveDetails(command.managerPositionId(), command.teamId(), jobRole)) return position;
		var previous = snapshot(position);
		var events = new java.util.ArrayList<PositionHistoryEvent>();
		String displayName = position.getJobRole().getName();
		if (!Objects.equals(previous.managerPositionId(), command.managerPositionId())) {
			var current = new OrganisationHistoryState.Position(id, command.managerPositionId(), previous.teamId(), previous.jobRoleId());
			events.add(new PositionHistoryEvent.ManagerChanged(previous, current, relationshipLabels(displayName,
					managerName(previous.managerPositionId()), managerName(current.managerPositionId()))));
			previous = current;
		}
		if (!Objects.equals(previous.teamId(), command.teamId())) {
			var current = new OrganisationHistoryState.Position(id, previous.managerPositionId(), command.teamId(), previous.jobRoleId());
			events.add(new PositionHistoryEvent.TeamChanged(previous, current, relationshipLabels(displayName,
					teamName(previous.teamId()), teamName(current.teamId()))));
			previous = current;
		}
		if (!previous.jobRoleId().equals(command.jobRoleId())) {
			var current = new OrganisationHistoryState.Position(id, previous.managerPositionId(), previous.teamId(), command.jobRoleId());
			events.add(new PositionHistoryEvent.JobRoleChanged(previous, current, relationshipLabels(displayName,
					position.getJobRole().getName(), jobRole.getName())));
		}
		position.replaceDetails(command.managerPositionId(), command.teamId(), jobRole);
		repository.flush();
		events.forEach(write::record);
		searchRefresh.refreshPosition(id);
		return position;
	}

	@Transactional
	public void delete(OrganisationChangeContext context, UUID id) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock(context);
		Position position = get(id);
		if (userRepository.existsByPositionId(id)) {
			throw new PositionOccupiedException(id);
		}
		if (repository.existsByManagerPositionId(id)) {
			throw new PositionInUseException(id);
		}
		try {
			repository.delete(position);
			repository.flush();
		}
		catch (DataIntegrityViolationException exception) {
			String constraint = DatabaseConstraint.name(exception).orElse(null);
			if ("fk_app_user_position".equals(constraint)) {
				throw new PositionOccupiedException(id);
			}
			if ("fk_org_position_manager".equals(constraint)) {
				throw new PositionInUseException(id);
			}
			throw exception;
		}
		organisationWrite.record(new PositionHistoryEvent.Deleted(snapshot(position), labels(position)));
	}

	private static OrganisationHistoryState.Position snapshot(Position position) {
		return new OrganisationHistoryState.Position(position.getId(), position.getManagerPositionId(), position.getTeamId(), position.getJobRole().getId());
	}
	private static Map<String, String> labels(Position position) { return Map.of("displayName", position.getJobRole().getName()); }
	private String managerName(UUID id) {
		return id == null ? "" : userRepository.findByPositionId(id).map(User::getFullName).orElseGet(() -> get(id).getJobRole().getName());
	}
	private String teamName(UUID id) { return id == null ? "" : teamService.get(id).getName(); }
	private static Map<String, String> relationshipLabels(String displayName, String previous, String current) {
		return Map.of("displayName", displayName, PositionHistoryEvent.PREVIOUS_REFERENCE_DISPLAY_NAME, previous,
				PositionHistoryEvent.CURRENT_REFERENCE_DISPLAY_NAME, current);
	}

	public void validateReplacement(UUID id, PositionCommand command) {
		validateReferences(command);
		reportingLineValidator.validate(id == null ? UUID.randomUUID() : id, command.managerPositionId());
	}

	private JobRole validateReferences(PositionCommand command) {
		if (command.teamId() != null) {
			teamService.get(command.teamId());
		}
		return jobRoleService.get(command.jobRoleId());
	}

	private static PositionListItem.Occupant occupant(
			PositionRepository.PositionListProjection projection) {
		if (projection.getOccupantId() == null) {
			return null;
		}
		return new PositionListItem.Occupant(
				projection.getOccupantId(),
				projection.getOccupantFullName(),
				projection.getOccupantEmail().value());
	}
}
