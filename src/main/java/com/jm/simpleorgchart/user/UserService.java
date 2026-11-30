package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.directory.DirectorySearchDocumentRepository;
import com.jm.simpleorgchart.directory.DirectorySearchDocument;
import com.jm.simpleorgchart.directory.DirectorySearchQuery;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionOccupiedException;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@Service
@Transactional(readOnly = true)
public class UserService {

	private final DirectorySearchRefreshService searchRefresh;

	private final DirectorySearchDocumentRepository searchDocuments;
	private final UserRepository repository;
	private final PositionService positionService;
	private final OrganisationWriteGuard organisationWriteGuard;

	public UserService(
			UserRepository repository,
			PositionService positionService,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh,
			DirectorySearchDocumentRepository searchDocuments) {
		this.searchDocuments = searchDocuments;
		this.searchRefresh = searchRefresh;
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
		searchRefresh.refreshPersonAndReports(saved.getId(), null);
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

	public List<User> search(UserSearchQuery query) {
		return searchPage(query.value(), 0, 100).users();
	}

	public UserListPage searchPage(String query, int page, int size) {
		if (page < 0 || size < 1 || size > 100 || (long)page * size > 10_000) throw new IllegalArgumentException("Invalid search page");
		var result = searchDocuments.search(DirectorySearchDocument.Scope.ADMIN,
				DirectorySearchQuery.of(query, page * size, size));
		var found = repository.findAllById(result.items().stream().map(DirectorySearchDocument::personId).toList());
		var byId = found.stream().collect(java.util.stream.Collectors.toMap(User::getId, java.util.function.Function.identity()));
		var ordered = result.items().stream().map(item -> byId.get(item.personId())).filter(java.util.Objects::nonNull).toList();
		return new UserListPage(ordered, page, size, result.total(), Math.toIntExact((result.total() + size - 1) / size));
	}

	@Transactional
	public User replace(UUID actorId, UUID targetId, UserCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = get(targetId);
		UUID oldPositionId = user.getPositionId();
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
		searchRefresh.refreshPersonAndReports(user.getId(), oldPositionId);
		return user;
	}

	@Transactional
	public User assignPosition(UUID userId, UUID positionId) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = get(userId);
		UUID oldPositionId = user.getPositionId();
		positionService.get(positionId);
		if (positionId.equals(user.getPositionId())) {
			return user;
		}
		requireVacant(positionId, userId);
		user.assignPosition(positionId);
		write.markChanged();
		searchRefresh.refreshPersonAndReports(user.getId(), oldPositionId);
		return user;
	}

	@Transactional
	public void delete(UUID actorId, UUID targetId) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = get(targetId);
		UUID oldPositionId = user.getPositionId();
		if (actorId.equals(targetId)) {
			throw new SelfAdminChangeNotAllowedException();
		}
		if (user.hasRole(UserRole.ADMIN)) {
			requireAnotherAdministrator(targetId);
		}
		repository.delete(user);
		repository.flush();
		searchRefresh.refreshPersonAndReports(targetId, oldPositionId);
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
