package com.jm.simpleorgchart.user;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.TeamService;

@Service
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository repository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;
	private final ReportingLineValidator reportingLineValidator;
	private final OrganisationWriteGuard organisationWriteGuard;

	public UserService(
			UserRepository repository,
			TeamService teamService,
			JobRoleService jobRoleService,
			ReportingLineValidator reportingLineValidator,
			OrganisationWriteGuard organisationWriteGuard) {
		this.repository = repository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
		this.reportingLineValidator = reportingLineValidator;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public User create(UserCommand command) {
		organisationWriteGuard.lock().markChanged();
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmail(email)) {
			throw new DuplicateEmailException(email);
		}
		validateManager(command.managerId());
		validateTeam(command.teamId());

		User user = User.create(
				command.fullName(),
				email,
				command.managerId(),
				command.teamId(),
				jobRoleService.get(command.jobRoleId()),
				command.supplierName(),
				command.roles());
		return repository.save(user);
	}

	public User get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
	}

	public List<User> list() {
		return repository.findAllByOrderByIdAsc();
	}

	public UserListPage list(UserListQuery query) {
		return repository.findPage(query);
	}

	public List<User> findUsersWithoutManager() {
		return repository.findAllByManagerIdIsNullOrderByIdAsc();
	}

	public List<User> findUsersByManagerId(UUID managerId) {
		get(managerId);
		return repository.findAllByManagerIdOrderByIdAsc(managerId);
	}

	public Map<UUID, Long> countReportsByManagerIds(Set<UUID> managerIds) {
		if (managerIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Long> counts = new LinkedHashMap<>();
		for (UserRepository.ReportCount count : repository.countReportsByManagerIds(managerIds)) {
			counts.put(count.getManagerId(), count.getReportCount());
		}
		return Map.copyOf(counts);
	}

	public List<User> search(UserSearchQuery query) {
		return repository.searchByFullName(query.escapedLikeValue());
	}

	@Transactional
	public User replace(UUID actorId, UUID targetId, UserCommand command) {
		organisationWriteGuard.lock().markChanged();
		User user = get(targetId);
		if (removesAdministrator(user, command)) {
			if (actorId.equals(targetId)) {
				throw new SelfAdminChangeNotAllowedException();
			}
			requireAnotherAdministrator(targetId);
		}
		if (targetId.equals(command.managerId())) {
			throw new IllegalArgumentException("A user cannot be their own manager");
		}
		reportingLineValidator.validate(targetId, command.managerId());
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmailAndIdNot(email, targetId)) {
			throw new DuplicateEmailException(email);
		}
		validateTeam(command.teamId());

		user.replaceDetails(
				command.fullName(),
				email,
				command.managerId(),
				command.teamId(),
				jobRoleService.get(command.jobRoleId()),
				command.supplierName(),
				command.roles());
		return user;
	}

	@Transactional
	public void delete(UUID actorId, UUID targetId) {
		organisationWriteGuard.lock().markChanged();
		User user = get(targetId);
		if (actorId.equals(targetId)) {
			throw new SelfAdminChangeNotAllowedException();
		}
		if (user.hasRole(UserRole.ADMIN)) {
			requireAnotherAdministrator(targetId);
		}
		if (repository.existsByManagerId(targetId)) {
			throw new UserInUseException(targetId);
		}
		try {
			repository.delete(user);
			repository.flush();
		}
		catch (DataIntegrityViolationException exception) {
			if (causeContains(exception, "fk_app_user_manager")) {
				throw new UserInUseException(targetId);
			}
			throw exception;
		}
	}

	private static boolean removesAdministrator(User user, UserCommand command) {
		return user.hasRole(UserRole.ADMIN) && !command.roles().contains(UserRole.ADMIN);
	}

	private void requireAnotherAdministrator(UUID targetId) {
		if (!repository.existsAdministratorOtherThan(targetId)) {
			throw new AdministratorRequiredException();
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

	private void validateManager(UUID managerId) {
		if (managerId != null && repository.findById(managerId).isEmpty()) {
			throw new UserNotFoundException(managerId);
		}
	}

	private void validateTeam(UUID teamId) {
		if (teamId != null) {
			teamService.get(teamId);
		}
	}
}
