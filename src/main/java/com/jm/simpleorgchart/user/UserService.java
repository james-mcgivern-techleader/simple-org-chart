package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Map;
import java.util.Objects;
import com.jm.simpleorgchart.history.OrganisationChangeContext;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.OrganisationHistoryStateReader;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;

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
	private final OrganisationHistoryStateReader historyState;
	private final com.jm.simpleorgchart.history.PersonHistorySnapshotReader personHistory;

	public UserService(
			UserRepository repository,
			PositionService positionService,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh,
			DirectorySearchDocumentRepository searchDocuments,
			OrganisationHistoryStateReader historyState, com.jm.simpleorgchart.history.PersonHistorySnapshotReader personHistory) {
		this.personHistory=personHistory;
		this.historyState = historyState;
		this.searchDocuments = searchDocuments;
		this.searchRefresh = searchRefresh;
		this.repository = repository;
		this.positionService = positionService;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public User create(OrganisationChangeContext context, UserCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock(context);
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmail(email)) {
			throw new DuplicateEmailException(email);
		}
		positionService.get(command.positionId());
		requireVacant(command.positionId(), null);
		User saved = repository.save(User.create(
				command.fullName(), email, command.positionId(), command.supplierName(), command.roles()));
		repository.flush();
		write.record(new PersonHistoryEvent.Created(historyState.readPerson(saved), Map.of()));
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
	public User replace(OrganisationChangeContext context, UUID targetId, UserCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock(context);
		UUID actorId = context.actor().id();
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
		var previous = historyState.readPerson(user);
		user.replaceDetails(
				command.fullName(), email, command.positionId(), command.supplierName(), command.roles());
		repository.flush();
		recordReplacement(write, previous, withPersonDetails(user, previous));
		searchRefresh.refreshPersonAndReports(user.getId(), oldPositionId);
		return user;
	}

	@Transactional
	public User assignPosition(OrganisationChangeContext context, UUID userId, UUID positionId) {
		OrganisationWrite write = organisationWriteGuard.lock(context);
		User user = get(userId);
		UUID oldPositionId = user.getPositionId();
		positionService.get(positionId);
		if (positionId.equals(user.getPositionId())) {
			return user;
		}
		requireVacant(positionId, userId);
		var previous = historyState.readPerson(user);
		user.assignPosition(positionId);
		repository.flush();
		write.record(new PersonHistoryEvent.PositionChanged(previous, withPersonDetails(user, previous), positionLabels(oldPositionId, positionId)));
		searchRefresh.refreshPersonAndReports(user.getId(), oldPositionId);
		return user;
	}

	@Transactional
	public void delete(OrganisationChangeContext context, UUID targetId) {
		OrganisationWrite write = organisationWriteGuard.lock(context);
		UUID actorId = context.actor().id();
		User user = get(targetId);
		UUID oldPositionId = user.getPositionId();
		if (actorId.equals(targetId)) {
			throw new SelfAdminChangeNotAllowedException();
		}
		if (user.hasRole(UserRole.ADMIN)) {
			requireAnotherAdministrator(targetId);
		}
		var previous = personHistory.retainForDeletion(user);
		repository.delete(user);
		repository.flush();
		searchRefresh.refreshPersonAndReports(targetId, oldPositionId);
		write.record(new PersonHistoryEvent.Deleted(previous, Map.of()));
	}

	private void recordReplacement(OrganisationWrite write, OrganisationHistoryState.Person previous, OrganisationHistoryState.Person current) {
		var details = new OrganisationHistoryState.Person(previous.id(), current.fullName(), current.email(), previous.positionId(),
				current.supplierName(), previous.roles(), previous.onboardingState(), previous.profile(), previous.customValues(), previous.hiddenFields(), previous.photo());
		if (!previous.equals(details)) write.record(new PersonHistoryEvent.DetailsChanged(previous, details, Map.of()));
		var roles = new OrganisationHistoryState.Person(details.id(), details.fullName(), details.email(), details.positionId(),
				details.supplierName(), current.roles(), details.onboardingState(), details.profile(), details.customValues(), details.hiddenFields(), details.photo());
		if (!details.equals(roles)) write.record(new PersonHistoryEvent.RolesChanged(details, roles, Map.of()));
		if (!Objects.equals(roles.positionId(), current.positionId())) {
			write.record(new PersonHistoryEvent.PositionChanged(roles, current, positionLabels(roles.positionId(), current.positionId())));
		}
	}

	private static OrganisationHistoryState.Person withPersonDetails(User user, OrganisationHistoryState.Person previous) {
		return new OrganisationHistoryState.Person(user.getId(), user.getFullName(), user.getEmail(), user.getPositionId(), user.getSupplierName(),
				user.getRoles(), user.getOnboardingState(), previous.profile(), previous.customValues(), previous.hiddenFields(), previous.photo());
	}

	private Map<String, String> positionLabels(UUID previous, UUID current) {
		return Map.of("previousReferenceDisplayName", previous == null ? "" : positionService.get(previous).getJobRole().getName(),
				"currentReferenceDisplayName", current == null ? "" : positionService.get(current).getJobRole().getName());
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
