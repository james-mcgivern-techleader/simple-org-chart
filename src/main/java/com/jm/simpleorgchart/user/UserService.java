package com.jm.simpleorgchart.user;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionOccupiedException;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@Service
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository repository;
	private final PositionService positionService;
	private final OrganisationWriteGuard organisationWriteGuard;

	public UserService(
			UserRepository repository,
			PositionService positionService,
			OrganisationWriteGuard organisationWriteGuard) {
		this.repository = repository;
		this.positionService = positionService;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public User create(UserCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock();
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmail(email)) {
			throw new DuplicateEmailException(email);
		}
		positionService.get(command.positionId());
		requireVacant(command.positionId(), null);
		User saved = repository.save(User.create(
				command.fullName(), email, command.positionId(), command.supplierName(), command.roles()));
		write.markChanged();
		return saved;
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
		Set<UUID> rootPositionIds = positionService.list().stream()
				.filter(position -> position.getManagerPositionId() == null)
				.map(Position::getId)
				.collect(Collectors.toSet());
		return repository.findAllByPositionIdIn(rootPositionIds).stream()
				.sorted(java.util.Comparator.comparing(User::getId))
				.toList();
	}

	public List<User> findUsersByManagerId(UUID managerId) {
		User manager = get(managerId);
		if (manager.getPositionId() == null) {
			return List.of();
		}
		Set<UUID> reportPositionIds = positionService.list().stream()
				.filter(position -> manager.getPositionId().equals(position.getManagerPositionId()))
				.map(Position::getId)
				.collect(Collectors.toSet());
		return repository.findAllByPositionIdIn(reportPositionIds).stream()
				.sorted(java.util.Comparator.comparing(User::getId))
				.toList();
	}

	public Map<UUID, Long> countReportsByManagerIds(Set<UUID> managerIds) {
		if (managerIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, User> managers = repository.findAllById(managerIds).stream()
				.collect(Collectors.toMap(User::getId, Function.identity()));
		Map<UUID, Long> positionReportCounts = positionService.list().stream()
				.filter(position -> position.getManagerPositionId() != null)
				.collect(Collectors.groupingBy(Position::getManagerPositionId, Collectors.counting()));
		Map<UUID, Long> result = new LinkedHashMap<>();
		for (UUID managerId : managerIds) {
			User manager = managers.get(managerId);
			if (manager != null && manager.getPositionId() != null) {
				long count = positionReportCounts.getOrDefault(manager.getPositionId(), 0L);
				if (count > 0) {
					result.put(managerId, count);
				}
			}
		}
		return Map.copyOf(result);
	}

	public List<User> search(UserSearchQuery query) {
		return repository.searchByFullName(query.escapedLikeValue());
	}

	@Transactional
	public User replace(UUID actorId, UUID targetId, UserCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = get(targetId);
		if (removesAdministrator(user, command)) {
			if (actorId.equals(targetId)) {
				throw new SelfAdminChangeNotAllowedException();
			}
			requireAnotherAdministrator(targetId);
		}
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmailAndIdNot(email, targetId)) {
			throw new DuplicateEmailException(email);
		}
		positionService.get(command.positionId());
		requireVacant(command.positionId(), targetId);
		if (user.hasEffectiveDetails(
				command.fullName(), email, command.positionId(), command.supplierName(), command.roles())) {
			return user;
		}
		user.replaceDetails(
				command.fullName(), email, command.positionId(), command.supplierName(), command.roles());
		write.markChanged();
		return user;
	}

	@Transactional
	public User assignPosition(UUID userId, UUID positionId) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = get(userId);
		positionService.get(positionId);
		if (positionId.equals(user.getPositionId())) {
			return user;
		}
		requireVacant(positionId, userId);
		user.assignPosition(positionId);
		write.markChanged();
		return user;
	}

	@Transactional
	public void delete(UUID actorId, UUID targetId) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = get(targetId);
		if (actorId.equals(targetId)) {
			throw new SelfAdminChangeNotAllowedException();
		}
		if (user.hasRole(UserRole.ADMIN)) {
			requireAnotherAdministrator(targetId);
		}
		repository.delete(user);
		repository.flush();
		write.markChanged();
	}

	private static boolean removesAdministrator(User user, UserCommand command) {
		return user.hasRole(UserRole.ADMIN) && !command.roles().contains(UserRole.ADMIN);
	}

	private void requireAnotherAdministrator(UUID targetId) {
		if (!repository.existsAdministratorOtherThan(targetId)) {
			throw new AdministratorRequiredException();
		}
	}

	private void requireVacant(UUID positionId, UUID allowedUserId) {
		repository.findByPositionId(positionId).ifPresent(occupant -> {
			if (!occupant.getId().equals(allowedUserId)) {
				throw new PositionOccupiedException(positionId);
			}
		});
	}
}
