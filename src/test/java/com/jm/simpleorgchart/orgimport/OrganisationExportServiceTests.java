package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

class OrganisationExportServiceTests {
	@Test
	void rejectsSerializedOutputOverFiveMillionBytesEvenWithinArrayAndFieldBounds() {
		String escapedName = "\u0001".repeat(196);
		var teams = IntStream.range(0, 1000).mapToObj(index -> new OrganisationDataSnapshot.TeamSnapshot(
				UUID.randomUUID(), escapedName + index, "#ffffff")).toList();
		var roles = IntStream.range(0, 1000).mapToObj(index -> new OrganisationDataSnapshot.JobRoleSnapshot(
				UUID.randomUUID(), escapedName + index)).toList();
		var people = IntStream.range(0, 1000).mapToObj(index -> new OrganisationDataSnapshot.PersonSnapshot(
				UUID.randomUUID(), escapedName, EmailAddress.of("person" + index + "@example.com"), null,
				teams.getFirst().id(), roles.getFirst().id(), escapedName, Set.of(UserRole.USER), UserOnboardingState.COMPLETE)).toList();
		var reader = mock(OrganisationDataSnapshotReader.class);
		when(reader.read()).thenReturn(new RevisionedOrganisationDataSnapshot(0, new OrganisationDataSnapshot(people, teams, roles)));
		var service = new OrganisationExportService(reader, new OrganisationExportDocumentFactory(), JsonMapper.builder().build());

		assertThatThrownBy(service::export)
				.hasMessage("Organisation export exceeds the portable JSON limits")
				.hasFieldOrPropertyWithValue("people", 1000)
				.hasFieldOrPropertyWithValue("teams", 1000)
				.hasFieldOrPropertyWithValue("jobRoles", 1000);
	}
}
