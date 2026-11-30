package com.jm.simpleorgchart.position;

import java.util.UUID;

/** Structural picker identity; personal optionals and occupant IDs are deliberately absent. */
public record PositionOptionResponse(UUID id, String fullName, String jobRole, String team) { }
