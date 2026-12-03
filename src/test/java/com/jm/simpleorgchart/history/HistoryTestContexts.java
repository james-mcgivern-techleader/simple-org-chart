package com.jm.simpleorgchart.history;

import java.util.UUID;

public final class HistoryTestContexts {
	private HistoryTestContexts() {}
	public static OrganisationChangeContext administrator() { return administrator(UUID.fromString("00000000-0000-0000-0000-000000002001")); }
	public static OrganisationChangeContext administrator(UUID actorId) {
		return new OrganisationChangeContext(new OrganisationChangeActor(actorId, "Test administrator"), OrganisationChangeSource.ADMINISTRATOR_EDIT, null, null, null, null);
	}
}
