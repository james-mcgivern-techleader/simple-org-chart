package com.jm.simpleorgchart.userimport;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserImportWorkflowController.class)
@Import({UserImportDraftService.class, UserImportWorkflowSession.class,
		UserImportDraftMappingPreviewer.class, UserImportDraftResponseFactory.class})
class UserImportWorkflowControllerTests {

	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Autowired MockMvc mockMvc;
	@Autowired UserImportDraftService service;
	@Autowired UserImportWorkflowSession workflow;

	@Test
	void emptyWorkflowReturnsNoContent() throws Exception {
		mockMvc.perform(get("/api/user-import-workflow").with(localLogin()))
				.andExpect(status().isNoContent()).andExpect(content().string(""));
	}

	@Test
	void discoversTheActorDraftWithCurrentSettingsSamplesAndValidator() throws Exception {
		MockHttpSession session = new MockHttpSession();
		UserImportDraftView draft;
		try {
			bind(session);
			draft = service.create(ACTOR_ID, "Name\nAda\n".getBytes(StandardCharsets.UTF_8), FirstRow.HEADER, Optional.empty());
			service.updateSettings(ACTOR_ID, draft.draft().id(), new UserImportDraftEtag(draft.draft().id(), 0),
					new UserImportDraftSettings(new UserImportMappings("Dr {Name}", null, null, null, null, null, null, false),
							ExistingEmailStrategy.SKIP));
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}
		mockMvc.perform(get("/api/user-import-workflow").session(session).with(localLogin()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("DRAFT"))
				.andExpect(jsonPath("$.draft.id").value(draft.draft().id().toString()))
				.andExpect(jsonPath("$.draft.etag").value("\"draft:" + draft.draft().id() + ":1\""))
				.andExpect(jsonPath("$.draft.columns[0].samples[0]").value("Ada"))
				.andExpect(jsonPath("$.draft.mappingSamples.FULL_NAME[0]").value("Dr Ada"))
				.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("SKIP"));
	}

	@Test
	void previewWorkflowReturnsNoContentUntilPreviewDiscoveryIsImplemented() throws Exception {
		MockHttpSession session = new MockHttpSession();
		try {
			bind(session);
			workflow.replace(new StoredUserImportPreview(UUID.randomUUID(), ACTOR_ID,
					new UserImportPreviewSettings(FirstRow.HEADER,
							new UserImportMappings("{Name}", "{Email}", "Engineer", null, null, null, null, false),
							ExistingEmailStrategy.ERROR),
					new ParsedImportSource(FirstRow.HEADER, List.of("Name", "Email"), 2,
							List.of(new CsvImportRow(2, List.of("Private", "private@example.com")))),
					0L, List.of(), List.of(), List.of(), List.of(), Optional.empty()));
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}
		mockMvc.perform(get("/api/user-import-workflow").session(session).with(localLogin()))
				.andExpect(status().isNoContent()).andExpect(content().string(""));
	}

	private static void bind(MockHttpSession session) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setSession(session);
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
	}

	private static RequestPostProcessor localLogin() {
		Instant now = Instant.parse("2026-11-01T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("sub", "draft-admin"));
		LocalOidcUser principal = new LocalOidcUser(ACTOR_ID, new DefaultOidcUser(Set.of(), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
