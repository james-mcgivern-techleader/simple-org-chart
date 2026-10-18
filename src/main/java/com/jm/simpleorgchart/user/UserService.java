package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.UUID;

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
}
