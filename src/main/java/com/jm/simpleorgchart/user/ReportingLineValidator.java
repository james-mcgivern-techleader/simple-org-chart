package com.jm.simpleorgchart.user;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
class ReportingLineValidator {

	private final UserRepository repository;

	ReportingLineValidator(UserRepository repository) {
		this.repository = repository;
	}

	void validate(UUID userId, UUID proposedManagerId) {
		if (proposedManagerId == null) {
			return;
		}

		Set<UUID> visited = new HashSet<>();
		UUID ancestorId = proposedManagerId;
		while (ancestorId != null) {
			if (userId.equals(ancestorId) || !visited.add(ancestorId)) {
				throw new ReportingCycleException();
			}
			UUID currentAncestorId = ancestorId;
			User ancestor = repository.findById(currentAncestorId)
					.orElseThrow(() -> new UserNotFoundException(currentAncestorId));
			ancestorId = ancestor.getManagerId();
		}
	}
}
