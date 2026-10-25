package com.jm.simpleorgchart.setup;

import java.util.UUID;

public record SetupStatus(SetupAccess access, SetupStep step, UUID jobRoleId, UUID teamId) {

	public static SetupStatus owner(ApplicationSetup setup) {
		return new SetupStatus(SetupAccess.OWNER, setup.getStep(), setup.getJobRoleId(), setup.getTeamId());
	}

	public static SetupStatus waiting() {
		return new SetupStatus(SetupAccess.WAITING, null, null, null);
	}
}
