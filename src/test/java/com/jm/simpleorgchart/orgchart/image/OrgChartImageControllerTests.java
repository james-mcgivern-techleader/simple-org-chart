package com.jm.simpleorgchart.orgchart.image;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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
import java.time.Instant;
import java.util.Map;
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
import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.user.UserRole;

@WebMvcTest(OrgChartImageController.class)
class OrgChartImageControllerTests {

	private static final byte[] SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><text>Exact bytes</text></svg>"
			.getBytes(StandardCharsets.UTF_8);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OrgChartImageService service;

	@MockitoBean
	private LocalUserAuthorization authorization;

	@BeforeEach
	void authorizeLocalUser() {
		when(authorization.isKnown(any())).thenReturn(true);
		when(authorization.hasRole(any(), eq(UserRole.USER))).thenReturn(true);
	}

	@Test
	void returnsExactSvgBytesWithRequiredSecurityAndCacheHeaders() throws Exception {
		when(service.renderSvg()).thenReturn(SVG);

		mockMvc.perform(get("/api/org-chart/image.svg").with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isOk())
				.andExpect(content().contentType("image/svg+xml"))
				.andExpect(content().bytes(SVG))
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("Content-Security-Policy",
						"default-src 'none'; style-src 'unsafe-inline'; sandbox"));
	}

	@Test
	void mapsInvalidHierarchyToStableJsonWhenTheClientOnlyAcceptsSvg() throws Exception {
		when(service.renderSvg()).thenThrow(new InvalidOrgChartException("Disconnected private cycle details"));

		mockMvc.perform(get("/api/org-chart/image.svg")
				.accept("image/svg+xml")
				.with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isConflict())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("ORG_CHART_INVALID"))
				.andExpect(jsonPath("$.message").value("Organisation chart is invalid"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/image.svg"))
				.andExpect(content().string(not(containsString("Disconnected private cycle details"))));
	}

	@Test
	void mapsUnavailableRendererToStableGenericServiceUnavailableError() throws Exception {
		when(service.renderSvg()).thenThrow(new OrgChartRenderException(OrgChartRenderException.Reason.UNAVAILABLE));

		mockMvc.perform(get("/api/org-chart/image.svg")
				.accept("image/svg+xml")
				.with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(4)))
				.andExpect(jsonPath("$.status").value(503))
				.andExpect(jsonPath("$.code").value("ORG_CHART_RENDER_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").value("Organisation chart rendering is unavailable"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/image.svg"))
				.andExpect(content().string(not(containsString("Org chart renderer"))))
				.andExpect(content().string(not(containsString("stderr"))))
				.andExpect(content().string(not(containsString("/usr/bin/dot"))))
				.andExpect(content().string(not(containsString("employee@example.com"))));
	}

	@Test
	void mapsRendererTimeoutToStableGenericGatewayTimeoutError() throws Exception {
		when(service.renderSvg()).thenThrow(new OrgChartRenderException(OrgChartRenderException.Reason.TIMEOUT));

		mockMvc.perform(get("/api/org-chart/image.svg")
				.accept("image/svg+xml")
				.with(oidcLogin().oidcUser(principal())))
				.andExpect(status().isGatewayTimeout())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(4)))
				.andExpect(jsonPath("$.status").value(504))
				.andExpect(jsonPath("$.code").value("ORG_CHART_RENDER_TIMEOUT"))
				.andExpect(jsonPath("$.message").value("Organisation chart rendering timed out"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/image.svg"))
				.andExpect(content().string(not(containsString("Org chart renderer"))))
				.andExpect(content().string(not(containsString("stderr"))))
				.andExpect(content().string(not(containsString("/usr/bin/dot"))))
				.andExpect(content().string(not(containsString("employee@example.com"))));
	}

	private static LocalOidcUser principal() {
		Instant now = Instant.parse("2026-10-24T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "org-chart-image-reader"));
		return new LocalOidcUser(UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
	}
}
