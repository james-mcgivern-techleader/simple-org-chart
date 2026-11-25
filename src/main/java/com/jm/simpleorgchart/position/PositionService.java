package com.jm.simpleorgchart.position;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.TeamService;

@Service
@Transactional(readOnly = true)
public class PositionService {

	private final PositionRepository repository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;
	private final PositionReportingLineValidator reportingLineValidator;
	private final OrganisationWriteGuard organisationWriteGuard;

	public PositionService(
			PositionRepository repository,
			TeamService teamService,
			JobRoleService jobRoleService,
			PositionReportingLineValidator reportingLineValidator,
			OrganisationWriteGuard organisationWriteGuard) {
		this.repository = repository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
		this.reportingLineValidator = reportingLineValidator;
		this.organisationWriteGuard = organisationWriteGuard;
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
		organisationWrite.markChanged();
		return saved;
	}

	public Position get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new PositionNotFoundException(id));
	}

	public List<Position> list() {
		return repository.findAllByOrderByIdAsc();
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
		organisationWrite.markChanged();
		return position;
	}

	private JobRole validateReferences(PositionCommand command) {
		if (command.teamId() != null) {
			teamService.get(command.teamId());
		}
		return jobRoleService.get(command.jobRoleId());
	}
}
