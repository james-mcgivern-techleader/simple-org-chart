package com.jm.simpleorgchart.position;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
public class PositionReportingLineValidator {

	private final PositionRepository repository;

	public PositionReportingLineValidator(PositionRepository repository) {
		this.repository = repository;
	}

	public void validate(UUID editedPositionId, UUID proposedManagerPositionId) {
		if (proposedManagerPositionId == null) {
			return;
		}
		if (proposedManagerPositionId.equals(editedPositionId)) {
			throw new IllegalArgumentException("A position cannot be its own manager");
		}

		Set<UUID> visited = new HashSet<>();
		UUID ancestorId = proposedManagerPositionId;
		while (ancestorId != null) {
			if (ancestorId.equals(editedPositionId) || !visited.add(ancestorId)) {
				throw new PositionReportingCycleException();
			}
			UUID currentAncestorId = ancestorId;
			Position ancestor = repository.findById(currentAncestorId)
					.orElseThrow(() -> new PositionNotFoundException(currentAncestorId));
			ancestorId = ancestor.getManagerPositionId();
		}
	}
}
