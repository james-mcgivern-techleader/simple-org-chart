package com.jm.simpleorgchart.position;

import java.util.UUID;

public class PositionOccupiedException extends RuntimeException {

	public PositionOccupiedException(UUID positionId) {
		super("Position is already occupied: " + positionId);
	}
}
