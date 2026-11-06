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

class OrganisationExportDocumentFactoryTests {

	private final OrganisationExportDocumentFactory factory = new OrganisationExportDocumentFactory();

	@Test
	void mapsOnlyPortableValuesInDeterministicOrderWithExplicitNulls() {
		UUID chiefId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID reportId = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID platformId = UUID.fromString("00000000-0000-0000-0000-000000000003");
		UUID operationsId = UUID.fromString("00000000-0000-0000-0000-000000000004");
		UUID engineerId = UUID.fromString("00000000-0000-0000-0000-000000000005");
		UUID analystId = UUID.fromString("00000000-0000-0000-0000-000000000006");
		OrganisationDocumentV1 document = factory.create(new OrganisationDataSnapshot(
				List.of(
						new OrganisationDataSnapshot.PersonSnapshot(reportId, "Zed Report",
								EmailAddress.of(" ZED@EXAMPLE.COM "), chiefId, platformId, engineerId,
								"Outside Partners", Set.of(UserRole.USER), UserOnboardingState.COMPLETE),
						new OrganisationDataSnapshot.PersonSnapshot(chiefId, "Ada Chief",
								EmailAddress.of("ada@example.com"), null, null, analystId, null,
								Set.of(UserRole.USER, UserRole.ADMIN), UserOnboardingState.PROFILE_PENDING)),
				List.of(
						new OrganisationDataSnapshot.TeamSnapshot(platformId, "platform", "#ABCDEF"),
						new OrganisationDataSnapshot.TeamSnapshot(operationsId, "Operations", "#123ABC")),
				List.of(
						new OrganisationDataSnapshot.JobRoleSnapshot(engineerId, "software engineer"),
						new OrganisationDataSnapshot.JobRoleSnapshot(analystId, "Analyst"))));

		assertThat(document).isEqualTo(new OrganisationDocumentV1(1,
				List.of(
						new OrganisationDocumentV1.TeamEntry("Operations", "#123abc"),
						new OrganisationDocumentV1.TeamEntry("platform", "#abcdef")),
				List.of(
						new OrganisationDocumentV1.JobRoleEntry("Analyst"),
						new OrganisationDocumentV1.JobRoleEntry("software engineer")),
				List.of(
						new OrganisationDocumentV1.PersonEntry("Ada Chief", "ada@example.com", "Analyst", null,
								null, null, true),
						new OrganisationDocumentV1.PersonEntry("Zed Report", "zed@example.com", "software engineer",
								"platform", "ada@example.com", "Outside Partners", false))));
	}

	@Test
	void rejectsAnExportWhenPeopleWithoutJobRolesCannotBeRepresented() {
		OrganisationDataSnapshot snapshot = new OrganisationDataSnapshot(
				List.of(new OrganisationDataSnapshot.PersonSnapshot(UUID.randomUUID(), "Provisioned",
						EmailAddress.of("provisioned@example.com"), null, null, null, null,
						Set.of(UserRole.USER), UserOnboardingState.PROVISIONED)),
				List.of(), List.of());

		assertThatThrownBy(() -> factory.create(snapshot))
				.isInstanceOf(OrganisationExportIncompleteProfilesException.class)
				.hasFieldOrPropertyWithValue("incompleteCount", 1);
	}
}
