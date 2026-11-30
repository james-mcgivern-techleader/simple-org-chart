package com.jm.simpleorgchart.directory;

import java.util.UUID;

/** Stable person and occupied-position references; never identify a chart target by email. */
public record DirectoryPersonSummary(UUID personId, UUID positionId, String fullName, String friendlyName,
		String jobRole, String team, String snippet,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String photoUrl) {
	public DirectoryPersonSummary {
		if (personId == null || positionId == null || fullName == null || fullName.isBlank()) throw new IllegalArgumentException("Directory summary is incomplete");
		friendlyName = friendlyName == null || friendlyName.isBlank() ? fullName : friendlyName;
	}
	public UUID id() { return personId; }
	public UUID occupiedPositionId() { return positionId; }
	public String preferredName() { return friendlyName; }
}
