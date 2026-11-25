package com.jm.simpleorgchart.position;

import java.util.UUID;

public class PositionInUseException extends RuntimeException {

	public PositionInUseException(UUID positionId) {
		super("Position has one or more reporting positions: " + positionId);
	}
}
