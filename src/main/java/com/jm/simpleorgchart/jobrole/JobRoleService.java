package com.jm.simpleorgchart.jobrole;

import java.util.List;
import java.util.UUID;
import java.util.Map;
import com.jm.simpleorgchart.history.OrganisationChangeContext;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.event.JobRoleHistoryEvent;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.api.DatabaseConstraint;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.position.PositionRepository;

@Service
@Transactional(readOnly = true)
public class JobRoleService {

	private final DirectorySearchRefreshService searchRefresh;

	private final JobRoleRepository repository;
	private final PositionRepository positionRepository;
	private final OrganisationWriteGuard organisationWriteGuard;

	public JobRoleService(
			JobRoleRepository repository,
			PositionRepository positionRepository,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh) {
		this.searchRefresh = searchRefresh;
		this.repository = repository;
		this.positionRepository = positionRepository;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public JobRole createDuringSetup(UUID owner, String name) {
		organisationWriteGuard.lock().requireSetupOwner(owner,com.jm.simpleorgchart.setup.SetupStep.JOB_ROLE);
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCase(normalizedName)) {
			throw new DuplicateJobRoleNameException(normalizedName);
		}
		return repository.save(JobRole.create(normalizedName));
	}

	@Transactional
	public JobRole create(OrganisationChangeContext context, String name) {
		var write = organisationWriteGuard.lock(context);
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCase(normalizedName)) throw new DuplicateJobRoleNameException(normalizedName);
		JobRole role = repository.save(JobRole.create(normalizedName));
		repository.flush();
		write.record(new JobRoleHistoryEvent.Created(snapshot(role), Map.of()));
		return role;
	}

	public JobRole get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new JobRoleNotFoundException(id));
	}

	public List<JobRole> list() {
		return repository.findAllByOrderByIdAsc();
	}

	@Transactional
	public JobRole replace(OrganisationChangeContext context, UUID id, String name) {
		var write = organisationWriteGuard.lock(context);
		JobRole role = get(id);
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
			throw new DuplicateJobRoleNameException(normalizedName);
		}
		boolean nameChanged = !role.getName().equals(normalizedName);
		if (!nameChanged) return role;
		var previous = snapshot(role);
		role.updateDetails(normalizedName);
		repository.flush();
		write.record(new JobRoleHistoryEvent.Renamed(previous, snapshot(role), Map.of()));
		searchRefresh.refreshJobRole(id);
		return role;
	}

	@Transactional
	public void delete(OrganisationChangeContext context, UUID id) {
		var write = organisationWriteGuard.lock(context);
		JobRole role = get(id);
		if (positionRepository.existsByJobRoleId(id)) {
			throw new JobRoleInUseException(id);
		}
		try {
			repository.delete(role);
			repository.flush();
		}
		catch (DataIntegrityViolationException exception) {
			if (DatabaseConstraint.name(exception).filter("fk_org_position_job_role"::equals).isPresent()) {
				throw new JobRoleInUseException(id);
			}
			throw exception;
		}
		write.record(new JobRoleHistoryEvent.Deleted(snapshot(role), Map.of()));
	}

	private static OrganisationHistoryState.JobRole snapshot(JobRole role) {
		return new OrganisationHistoryState.JobRole(role.getId(), role.getName());
	}
}
