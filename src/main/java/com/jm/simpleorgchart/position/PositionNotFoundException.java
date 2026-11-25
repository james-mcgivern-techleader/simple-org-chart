package com.jm.simpleorgchart.position;

import java.util.UUID;

public class PositionNotFoundException extends RuntimeException {

	public PositionNotFoundException(UUID id) {
		super("Position not found: " + id);
	}
}
