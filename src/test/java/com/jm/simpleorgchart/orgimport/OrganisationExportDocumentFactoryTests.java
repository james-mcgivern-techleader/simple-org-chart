package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;
import tools.jackson.databind.json.JsonMapper;

class OrganisationExportDocumentFactoryTests {
	private final OrganisationExportDocumentFactory factory = new OrganisationExportDocumentFactory();
	private final UUID personId = UUID.fromString("00000000-0000-0000-0000-000000000010");
	private final UUID roleId = UUID.fromString("00000000-0000-0000-0000-000000000020");
	private final UUID teamId = UUID.fromString("00000000-0000-0000-0000-000000000030");
	private final UUID first = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private final UUID last = UUID.fromString("80000000-0000-0000-0000-000000000001");

	@Test
	void exportsVacanciesAndOccupiedPositionsInUuidTextOrderWithOnlyPortableValues() {
		var snapshot = new OrganisationDataSnapshot(List.of(person(UserOnboardingState.COMPLETE)),
				List.of(new OrganisationDataSnapshot.PositionSnapshot(last, roleId, teamId, first, personId),
						new OrganisationDataSnapshot.PositionSnapshot(first, roleId, null, null, null)),
				List.of(new OrganisationDataSnapshot.TeamSnapshot(teamId, "Platform", "#ABCDEF")),
				List.of(new OrganisationDataSnapshot.JobRoleSnapshot(roleId, "Engineer")));
		var document = factory.create(snapshot);
		assertThat(document.positions()).containsExactly(
				new OrganisationDocumentV1.PositionEntry(first.toString(), "Engineer", null, null, null),
				new OrganisationDocumentV1.PositionEntry(last.toString(), "Engineer", "Platform", first.toString(), "ada@example.com"));
		assertThat(document.people()).containsExactly(new OrganisationDocumentV1.PersonEntry("Ada", "ada@example.com", null, true));
		assertThat(document.teams()).containsExactly(new OrganisationDocumentV1.TeamEntry("Platform", "#abcdef"));
		var mapper = JsonMapper.builder().build();
		String json = mapper.writeValueAsString(document);
		assertThat(json).doesNotContain(personId.toString(), roleId.toString(), teamId.toString(), "managerEmail", "missingNullableProperties", "onboardingState");
		var parsed = (OrganisationJsonParseResult.Accepted) new OrganisationJsonParser().parse(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		assertThat(parsed.document()).isEqualTo(document);
		assertThat(new OrganisationDocumentValidator().validate(parsed.document())).isEmpty();
	}

	@Test
	void blocksPositionlessProvisionedPeopleEvenWhenCataloguesAndVacanciesExist() {
		var snapshot = new OrganisationDataSnapshot(List.of(person(UserOnboardingState.PROVISIONED)),
				List.of(new OrganisationDataSnapshot.PositionSnapshot(first, roleId, null, null, null)),
				List.of(), List.of(new OrganisationDataSnapshot.JobRoleSnapshot(roleId, "Engineer")));
		assertThatThrownBy(() -> factory.create(snapshot)).isInstanceOf(OrganisationExportIncompleteProfilesException.class)
				.hasFieldOrPropertyWithValue("incompleteCount", 1).hasMessage("Organisation export requires complete profiles");
	}

	@Test
	void exportsProvisionedPeopleWhenTheyOccupyAPosition() {
		var snapshot = new OrganisationDataSnapshot(List.of(person(UserOnboardingState.PROVISIONED)),
				List.of(new OrganisationDataSnapshot.PositionSnapshot(first, roleId, null, null, personId)),
				List.of(), List.of(new OrganisationDataSnapshot.JobRoleSnapshot(roleId, "Engineer")));
		assertThat(factory.create(snapshot).positions().getFirst().occupantEmail()).isEqualTo("ada@example.com");
	}

	private OrganisationDataSnapshot.PersonSnapshot person(UserOnboardingState state) {
		return new OrganisationDataSnapshot.PersonSnapshot(personId, "Ada", EmailAddress.of(" ADA@EXAMPLE.COM "), null,
				Set.of(UserRole.USER, UserRole.ADMIN), state);
	}
}
