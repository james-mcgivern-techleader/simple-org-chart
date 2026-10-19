package com.jm.simpleorgchart.user;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository repository;

	public UserService(UserRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public User create(UserCommand command) {
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmail(email)) {
			throw new DuplicateEmailException(email);
		}

		User user = User.create(
				command.fullName(),
				email,
				command.managerId(),
				command.teamId(),
				command.jobRole(),
				command.roles());
		return repository.save(user);
	}

	public User get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
	}

	public List<User> list() {
		return repository.findAllByOrderByIdAsc();
	}

	public List<User> search(UserSearchQuery query) {
		return repository.searchByFullName(query.escapedLikeValue());
	}

	public List<UserTree> getUserTree() {
		List<User> users = repository.findAllByOrderByIdAsc();
		Map<UUID, List<User>> reportsByManagerId = users.stream()
				.filter(user -> user.getManagerId() != null)
				.collect(Collectors.groupingBy(
						User::getManagerId,
						LinkedHashMap::new,
						Collectors.toList()));

		return users.stream()
				.filter(user -> user.getManagerId() == null)
				.map(user -> buildTree(user, reportsByManagerId))
				.toList();
	}

	@Transactional
	public User replace(UUID id, UserCommand command) {
		User user = get(id);
		EmailAddress email = EmailAddress.of(command.email());
		if (repository.existsByEmailAndIdNot(email, id)) {
			throw new DuplicateEmailException(email);
		}

		user.replaceDetails(
				command.fullName(),
				email,
				command.managerId(),
				command.teamId(),
				command.jobRole(),
				command.roles());
		return user;
	}

	@Transactional
	public void delete(UUID id) {
		repository.delete(get(id));
	}

	private UserTree buildTree(User user, Map<UUID, List<User>> reportsByManagerId) {
		List<UserTree> reports = reportsByManagerId.getOrDefault(user.getId(), List.of()).stream()
				.map(report -> buildTree(report, reportsByManagerId))
				.toList();
		return new UserTree(user, reports);
	}
}
