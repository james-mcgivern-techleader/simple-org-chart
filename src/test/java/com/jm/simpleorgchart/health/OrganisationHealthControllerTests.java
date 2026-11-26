package com.jm.simpleorgchart.health;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

@WebMvcTest(OrganisationHealthController.class)
class OrganisationHealthControllerTests {

	private static final UUID TEAM_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000012");
	private static final UUID FIRST_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000013");
	private static final UUID SECOND_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000014");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OrganisationHealthService service;

	@MockitoBean
	private LocalUserAuthorization authorization;

	@Test
	void returnsOnlyTheOrderedOverviewForAUser() throws Exception {
		when(authorization.hasRole(any(), eq(UserRole.USER))).thenReturn(true);
		when(authorization.hasRole(any(), eq(UserRole.ADMIN))).thenReturn(false);
		when(service.calculate(false)).thenReturn(snapshot(null));

		mockMvc.perform(get("/api/organisation-health").with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.*", hasSize(1)))
				.andExpect(jsonPath("$.overview.*", hasSize(9)))
				.andExpect(jsonPath("$.overview.totalPeople").value(12))
				.andExpect(jsonPath("$.overview.totalPositions").value(15))
				.andExpect(jsonPath("$.overview.occupiedPositions").value(12))
				.andExpect(jsonPath("$.overview.vacantPositions").value(3))
				.andExpect(jsonPath("$.overview.vacancyRate").value(20))
				.andExpect(jsonPath("$.overview.contractorCount").value(3))
				.andExpect(jsonPath("$.overview.totalTeams").value(2))
				.andExpect(jsonPath("$.overview.teamSizes", hasSize(1)))
				.andExpect(jsonPath("$.overview.teamSizes[0].teamId").value(TEAM_ID.toString()))
				.andExpect(jsonPath("$.overview.teamSizes[0].teamName").value("Platform"))
				.andExpect(jsonPath("$.overview.teamSizes[0].colour").value("#123abc"))
				.andExpect(jsonPath("$.overview.teamSizes[0].memberCount").value(7))
				.andExpect(jsonPath("$.overview.structure.managerCount").value(4))
				.andExpect(jsonPath("$.overview.structure.averageManagerSpan").value(2.25))
				.andExpect(jsonPath("$.overview.structure.maximumManagerSpan").value(5))
				.andExpect(jsonPath("$.overview.structure.averageReportingDepth").value(1.5))
				.andExpect(jsonPath("$.overview.structure.maximumReportingDepth").value(3))
				.andExpect(jsonPath("$.attention").doesNotExist());

		verify(service).calculate(false);
	}

	@Test
	void returnsEveryAttentionFieldForAnAdministrator() throws Exception {
		when(authorization.hasRole(any(), eq(UserRole.USER))).thenReturn(true);
		when(authorization.hasRole(any(), eq(UserRole.ADMIN))).thenReturn(true);
		OrganisationHealthSnapshot.Attention attention = new OrganisationHealthSnapshot.Attention(
				2,
				List.of(position()),
				List.of(position()),
				List.of(person()),
				List.of(new OrganisationHealthSnapshot.TeamIndicator(TEAM_ID, "Platform")),
				List.of(new OrganisationHealthSnapshot.SimilarJobRoles(
						FIRST_ROLE_ID, "Software Engineer", SECOND_ROLE_ID, "Software Enginer")),
				List.of(new OrganisationHealthSnapshot.ManagerSpan(USER_ID, "Engineer", "Ada Lovelace", false, 11)),
				List.of(new OrganisationHealthSnapshot.ManagerSpan(TEAM_ID, "Director", null, true, 2)));
		when(service.calculate(true)).thenReturn(snapshot(attention));

		mockMvc.perform(get("/api/organisation-health").with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.*", hasSize(2)))
				.andExpect(jsonPath("$.attention.*", hasSize(8)))
				.andExpect(jsonPath("$.attention.additionalRootCount").value(2))
				.andExpect(jsonPath("$.attention.rootCandidates[0].positionId").value(USER_ID.toString()))
				.andExpect(jsonPath("$.attention.rootCandidates[0].occupantFullName").value("Ada Lovelace"))
				.andExpect(jsonPath("$.attention.positionsWithoutTeams", hasSize(1)))
				.andExpect(jsonPath("$.attention.incompleteProfiles", hasSize(1)))
				.andExpect(jsonPath("$.attention.onePersonTeams[0].teamId").value(TEAM_ID.toString()))
				.andExpect(jsonPath("$.attention.onePersonTeams[0].teamName").value("Platform"))
				.andExpect(jsonPath("$.attention.similarJobRoles[0].firstRoleId").value(FIRST_ROLE_ID.toString()))
				.andExpect(jsonPath("$.attention.similarJobRoles[0].firstRoleName").value("Software Engineer"))
				.andExpect(jsonPath("$.attention.similarJobRoles[0].secondRoleId").value(SECOND_ROLE_ID.toString()))
				.andExpect(jsonPath("$.attention.similarJobRoles[0].secondRoleName").value("Software Enginer"))
				.andExpect(jsonPath("$.attention.wideManagerSpans[0].positionId").value(USER_ID.toString()))
				.andExpect(jsonPath("$.attention.wideManagerSpans[0].occupantFullName").value("Ada Lovelace"))
				.andExpect(jsonPath("$.attention.wideManagerSpans[0].directReportCount").value(11))
				.andExpect(jsonPath("$.attention.vacantManagers[0].*", hasSize(5)))
				.andExpect(jsonPath("$.attention.vacantManagers[0].vacant").value(true))
				.andExpect(jsonPath("$.attention.vacantManagers[0].positionId").value(TEAM_ID.toString()))
				.andExpect(jsonPath("$.attention.vacantManagers[0].directReportCount").value(2));

		verify(service).calculate(true);
	}

	private static OrganisationHealthSnapshot snapshot(OrganisationHealthSnapshot.Attention attention) {
		return new OrganisationHealthSnapshot(
				new OrganisationHealthSnapshot.Overview(
						15, 12, 3, 20,
						12,
						3,
						2,
						List.of(new OrganisationHealthSnapshot.TeamSize(TEAM_ID, "Platform", "#123abc", 7)),
						new OrganisationHealthSnapshot.Structure(4, 2.25, 5, 1.5, 3)),
				attention);
	}

	private static OrganisationHealthSnapshot.PositionIndicator position() {
		return new OrganisationHealthSnapshot.PositionIndicator(USER_ID, "Engineer", "Ada Lovelace", false);
	}

	private static OrganisationHealthSnapshot.Person person() {
		return new OrganisationHealthSnapshot.Person(USER_ID, "Ada Lovelace");
	}

	private static LocalOidcUser principal() {
		Instant now = Instant.parse("2026-11-06T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("health-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "health-reader"));
		return new LocalOidcUser(UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
	}
}
