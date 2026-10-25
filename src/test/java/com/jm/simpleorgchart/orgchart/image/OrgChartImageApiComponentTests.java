package com.jm.simpleorgchart.orgchart.image;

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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
class OrgChartImageApiComponentTests extends PostgresIntegrationTest {

	private static final byte[] SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><text>Authenticated</text></svg>"
			.getBytes(StandardCharsets.UTF_8);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private OrgChartImageService service;

	@BeforeEach
	void setUp() {
		userRepository.deleteAll();
		when(service.renderSvg()).thenReturn(SVG);
	}

	@Test
	void userReceivesExactSvgResponse() throws Exception {
		User reader = save("Reader", "reader-image@example.com", Set.of(UserRole.USER));

		assertSuccessfulImage(reader);
	}

	@Test
	void administratorWithUserMembershipReceivesExactSvgResponse() throws Exception {
		User administrator = save("Administrator", "admin-image@example.com",
				Set.of(UserRole.USER, UserRole.ADMIN));

		assertSuccessfulImage(administrator);
	}

	@Test
	void anonymousCallerReceivesEstablishedUnauthorizedError() throws Exception {
		mockMvc.perform(get("/api/org-chart/image.svg"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.message").value("Authentication is required"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/image.svg"));
	}

	@Test
	void authenticatedLocalUserWithoutUserMembershipReceivesEstablishedForbiddenError() throws Exception {
		User noLongerAuthorized = save("No role", "no-role-image@example.com", Set.of(UserRole.USER));
		jdbcTemplate.update("delete from app_user_role where user_id = ?", noLongerAuthorized.getId());

		mockMvc.perform(get("/api/org-chart/image.svg")
				.with(oidcLogin().oidcUser(principal(noLongerAuthorized.getId()))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.message").value("Access is denied"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/image.svg"));
	}

	private void assertSuccessfulImage(User user) throws Exception {
		mockMvc.perform(get("/api/org-chart/image.svg").with(oidcLogin().oidcUser(principal(user.getId()))))
				.andExpect(status().isOk())
				.andExpect(content().contentType("image/svg+xml"))
				.andExpect(content().bytes(SVG))
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("Content-Security-Policy",
						"default-src 'none'; style-src 'unsafe-inline'; sandbox"));
	}

	private User save(String name, String email, Set<UserRole> roles) {
		return userRepository.saveAndFlush(User.create(name, EmailAddress.of(email), null, null, null, roles));
	}

	private static LocalOidcUser principal(UUID userId) {
		Instant now = Instant.parse("2026-10-24T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
	}
}
