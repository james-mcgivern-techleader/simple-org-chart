package com.jm.simpleorgchart.jobrole;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.position.PositionRepository;

@Service
@Transactional(readOnly = true)
public class JobRoleService {

	private final JobRoleRepository repository;
	private final PositionRepository positionRepository;
	private final OrganisationWriteGuard organisationWriteGuard;

	public JobRoleService(
			JobRoleRepository repository,
			PositionRepository positionRepository,
			OrganisationWriteGuard organisationWriteGuard) {
		this.repository = repository;
		this.positionRepository = positionRepository;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public JobRole create(String name) {
		organisationWriteGuard.lock().markChanged();
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCase(normalizedName)) {
			throw new DuplicateJobRoleNameException(normalizedName);
		}
		return repository.save(JobRole.create(normalizedName));
	}

	public JobRole get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new JobRoleNotFoundException(id));
	}

	public List<JobRole> list() {
		return repository.findAllByOrderByIdAsc();
	}

	@Transactional
	public JobRole replace(UUID id, String name) {
		organisationWriteGuard.lock().markChanged();
		JobRole role = get(id);
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
			throw new DuplicateJobRoleNameException(normalizedName);
		}
		role.updateDetails(normalizedName);
		return role;
	}

	@Transactional
	public void delete(UUID id) {
		organisationWriteGuard.lock().markChanged();
		JobRole role = get(id);
		if (positionRepository.existsByJobRoleId(id)) {
			throw new JobRoleInUseException(id);
		}
		try {
			repository.delete(role);
			repository.flush();
		}
		catch (DataIntegrityViolationException exception) {
			if (causeContains(exception, "fk_org_position_job_role")) {
				throw new JobRoleInUseException(id);
			}
			throw exception;
		}
	}

	private static boolean causeContains(Throwable throwable, String value) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getMessage() != null && current.getMessage().contains(value)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}
}
