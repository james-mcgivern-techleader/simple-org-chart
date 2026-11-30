package com.jm.simpleorgchart.position;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
	public Position create(PositionCommand command) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock();
		JobRole jobRole = validateReferences(command);
		Position position = Position.create(command.managerPositionId(), command.teamId(), jobRole);
		reportingLineValidator.validate(position.getId(), command.managerPositionId());
		Position saved = repository.save(position);
		organisationWrite.markChanged();
		return saved;
	}

	@Transactional
	public Position createImported(UUID id, PositionCommand command) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock();
		JobRole jobRole = validateReferences(command);
		reportingLineValidator.validate(id, command.managerPositionId());
		Position saved = repository.save(Position.imported(
				id, command.managerPositionId(), command.teamId(), jobRole));
		searchRefresh.refreshPosition(saved.getId());
		organisationWrite.markChanged();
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
	public Position replace(UUID id, PositionCommand command) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock();
		Position position = get(id);
		JobRole jobRole = validateReferences(command);
		reportingLineValidator.validate(id, command.managerPositionId());
		if (position.hasEffectiveDetails(command.managerPositionId(), command.teamId(), jobRole)) {
			return position;
		}
		position.replaceDetails(command.managerPositionId(), command.teamId(), jobRole);
		searchRefresh.refreshPosition(id);
		organisationWrite.markChanged();
		return position;
	}

	@Transactional
	public void delete(UUID id) {
		OrganisationWrite organisationWrite = organisationWriteGuard.lock();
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
		organisationWrite.markChanged();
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
