package com.jm.simpleorgchart.jobrole;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

@Service
@Transactional(readOnly = true)
public class JobRoleService {

	private final JobRoleRepository repository;

	public JobRoleService(JobRoleRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public JobRole create(String name) {
		if (repository.existsByNameIgnoreCase(name)) {
			throw new DuplicateJobRoleNameException(name);
		}
		return repository.save(JobRole.create(name));
	}

	public JobRole get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new JobRoleNotFoundException(id));
	}

	public List<JobRole> list() {
		return repository.findAllByOrderByIdAsc();
	}

	@Transactional
	public JobRole replace(UUID id, String name) {
		JobRole role = get(id);
		if (repository.existsByNameIgnoreCaseAndIdNot(name, id)) {
			throw new DuplicateJobRoleNameException(name);
		}
		role.updateDetails(name);
		return role;
	}

	@Transactional
	public void delete(UUID id) {
		JobRole role = get(id);
		try {
			repository.delete(role);
			repository.flush();
		}
		catch (DataIntegrityViolationException exception) {
			if (causeContains(exception, "fk_app_user_job_role")) {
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
