package com.jm.simpleorgchart.orgimport;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Deterministic occupied-position fixtures for tests focused on the surrounding workflow. */
final class OrganisationImportFixtures {
	static UUID positionId(String email) { return UUID.nameUUIDFromBytes(email.strip().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)); }
	static OrganisationDocumentV1 document(List<OrganisationDocumentV1.TeamEntry> teams, List<OrganisationDocumentV1.JobRoleEntry> roles,
			List<OrganisationDocumentV1.PersonEntry> people) {
		String role = roles.isEmpty() ? "Engineer" : roles.getFirst().name();
		var positions = people.stream().filter(p -> p.email() != null && p.email().contains("@"))
			.map(p -> new OrganisationDocumentV1.PositionEntry(positionId(p.email()).toString(), role, null, null, p.email())).toList();
		return new OrganisationDocumentV1(1, teams, roles, positions, people);
	}
	static OrganisationDataSnapshot snapshot(List<OrganisationDataSnapshot.PersonSnapshot> people,
			List<OrganisationDataSnapshot.TeamSnapshot> teams, List<OrganisationDataSnapshot.JobRoleSnapshot> roles) {
		var positions = roles.isEmpty() ? List.<OrganisationDataSnapshot.PositionSnapshot>of() : people.stream()
			.filter(p -> p.onboardingState() != com.jm.simpleorgchart.user.UserOnboardingState.PROVISIONED)
			.map(p -> new OrganisationDataSnapshot.PositionSnapshot(positionId(p.email().value()), roles.getFirst().id(), null, null, p.id())).toList();
		return new OrganisationDataSnapshot(people, positions, teams, roles);
	}
}
