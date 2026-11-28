package com.jm.simpleorgchart.orgimport;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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
import com.jm.simpleorgchart.setup.ApplicationSetupAuthorization;
import com.jm.simpleorgchart.user.UserRole;

@WebMvcTest(OrganisationExportController.class)
class OrganisationExportControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OrganisationExportService service;

	@MockitoBean
	private LocalUserAuthorization authorization;

	@MockitoBean
	private ApplicationSetupAuthorization applicationSetupAuthorization;

	@MockitoBean
	private Clock clock;

	@BeforeEach
	void authorizeAdministrator() {
		when(authorization.isKnown(any())).thenReturn(true);
		when(authorization.hasRole(any(), eq(UserRole.ADMIN))).thenReturn(true);
		when(applicationSetupAuthorization.canMutateNormally(any())).thenReturn(true);
		when(clock.instant()).thenReturn(Instant.parse("2026-11-06T14:25:30Z"));
		when(clock.getZone()).thenReturn(ZoneOffset.UTC);
	}

	@Test
	void returnsAnAttachmentWithThePortableJsonHeaders() throws Exception {
		byte[] json = "{\n  \"orgVersion\" : 1\n}\n".getBytes(StandardCharsets.UTF_8);
		when(service.export()).thenReturn(json);

		mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isOk())
				.andExpect(content().contentType("application/json;charset=UTF-8"))
				.andExpect(content().bytes(json))
				.andExpect(header().string("Content-Disposition",
						"attachment; filename=\"simple-org-chart-2026-11-06T142530Z.json\""))
				.andExpect(header().string("Cache-Control", "no-store"));
	}

	@Test
	void mapsIncompleteProfilesToTheCountOnlyConflictBody() throws Exception {
		when(service.export()).thenThrow(new OrganisationExportIncompleteProfilesException(2));

		mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(5)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("ORGANISATION_EXPORT_INCOMPLETE_PROFILES"))
				.andExpect(jsonPath("$.message").value("Organisation export requires complete profiles"))
				.andExpect(jsonPath("$.path").value("/api/organisation-export"))
				.andExpect(jsonPath("$.incompleteProfiles").value(2));
	}

	@Test
	void mapsPortableLimitToTheCountOnlyConflictBody() throws Exception {
		OrganisationDataSnapshot empty = new OrganisationDataSnapshot(List.of(), List.of(), List.of(), List.of());
		when(service.export()).thenThrow(new OrganisationExportLimitExceededException(empty));

		mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isConflict())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(8)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("ORGANISATION_EXPORT_LIMIT_EXCEEDED"))
				.andExpect(jsonPath("$.message").value("Organisation export exceeds the portable JSON limits"))
				.andExpect(jsonPath("$.path").value("/api/organisation-export"))
				.andExpect(jsonPath("$.people").value(0))
				.andExpect(jsonPath("$.teams").value(0))
				.andExpect(jsonPath("$.jobRoles").value(0))
				.andExpect(jsonPath("$.positions").value(0));
	}

	private static LocalOidcUser principal() {
		Instant now = Instant.parse("2026-11-06T14:25:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "organisation-export-admin"));
		return new LocalOidcUser(UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
	}
}
