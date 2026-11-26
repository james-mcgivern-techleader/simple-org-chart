package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.annotation.SessionScope;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserImportWorkflowController.class)
@Import({UserImportDraftService.class,
		UserImportDraftMappingPreviewer.class, UserImportDraftResponseFactory.class,
		UserImportPreviewResponseFactory.class,
		UserImportWorkflowControllerTests.ControlledSessionConfiguration.class})
class UserImportWorkflowControllerTests {

	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Autowired MockMvc mockMvc;
	@Autowired UserImportDraftService service;
	@Autowired UserImportWorkflowSession workflow;
	@Autowired ControlledWorkflowSession controlledWorkflow;
	@MockitoBean UserImportSnapshotReader snapshotReader;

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
	void discoversInvalidStaleAndConfirmedPreviewsThroughTheEnrichedPreviewProjection() throws Exception {
		for (PreviewState state : List.of(
				new PreviewState(false, false, 7),
				new PreviewState(true, false, 8),
				new PreviewState(true, true, 7))) {
		MockHttpSession session = new MockHttpSession();
		UUID previewId = UUID.randomUUID();
		try {
			bind(session);
			workflow.replace(new StoredUserImportPreview(previewId, ACTOR_ID,
					new UserImportPreviewSettings(FirstRow.HEADER,
							new UserImportMappings("{Name}", "{Email}", "Engineer", null, null, null, null, false),
							ExistingEmailStrategy.ERROR),
					new ParsedImportSource(FirstRow.HEADER, List.of("Name", "Email"), 2,
							List.of(new CsvImportRow(2, List.of("Private", "private@example.com")))),
					7L,
					List.of(new UserImportRowResult(2, UserImportRowAction.INVALID, null,
							new UserImportRowValues("Private", "private@example.com", null, null,
									"Engineer", null, false),
							List.of(), List.of(UserImportIssueCode.INVALID_EMAIL))),
					List.of(new UserImportIssue(UserImportIssueCode.INVALID_EMAIL, UserImportIssuePhase.ROW,
							2L, UserImportField.EMAIL, null, UserImportIssueCode.INVALID_EMAIL.message())),
					List.of(new UserImportTeamReview("Platform", "#ffffff", 2)),
					List.of(new UserImportJobRoleReview("Engineer", 3)),
					1,
					state.valid()
							? Optional.of(new UserImportProposal(
									new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of()))
							: Optional.empty(),
					state.confirmed()));
			when(snapshotReader.currentRevision()).thenReturn((long) state.currentRevision());
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}
		mockMvc.perform(get("/api/user-import-workflow").session(session).with(localLogin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.kind").value("PREVIEW"))
				.andExpect(jsonPath("$.draft").doesNotExist())
				.andExpect(jsonPath("$.preview.id").value(previewId.toString()))
				.andExpect(jsonPath("$.preview.valid").value(state.valid()))
				.andExpect(jsonPath("$.preview.stale").value(state.currentRevision() != 7))
				.andExpect(jsonPath("$.preview.confirmed").value(state.confirmed()))
				.andExpect(jsonPath("$.preview.rows[0].values.email").value("private@example.com"))
				.andExpect(jsonPath("$.preview.newTeams[0].referencedRowCount").value(2))
				.andExpect(jsonPath("$.preview.newJobRoles[0].referencedRowCount").value(3))
				.andExpect(jsonPath("$.preview.summary.proposedAdministratorCount").value(1));
		}
	}

	@Test
	void replacementAfterDiscoveryCaptureReturnsOneConsistentSnapshotInsteadOfNotFound() throws Exception {
		MockHttpSession session = new MockHttpSession();
		CountDownLatch captured = new CountDownLatch(1);
		CountDownLatch resume = new CountDownLatch(1);
		UserImportDraftView original;
		try {
			bind(session);
			UserImportDraftView uploaded = service.create(ACTOR_ID, "Name\nAda\n".getBytes(StandardCharsets.UTF_8),
					FirstRow.HEADER, Optional.empty());
			original = service.updateSettings(ACTOR_ID, uploaded.draft().id(), new UserImportDraftEtag(uploaded.draft().id(), 0),
					new UserImportDraftSettings(new UserImportMappings("Dr {Name}", null, null, null, null, null, null, false),
							ExistingEmailStrategy.SKIP));
			controlledWorkflow.pauseNextCapture(captured, resume);
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<ResultActions> discovery = executor.submit(() -> mockMvc.perform(
					get("/api/user-import-workflow").session(session).with(localLogin())));
			UserImportDraftView replacement;
			try {
				assertThat(captured.await(5, TimeUnit.SECONDS)).as("Discovery captured the current workflow").isTrue();
				bind(session);
				replacement = service.create(ACTOR_ID, "Name\nGrace\n".getBytes(StandardCharsets.UTF_8),
						FirstRow.HEADER, Optional.empty());
			} finally {
				RequestContextHolder.resetRequestAttributes();
				resume.countDown();
			}
			discovery.get(5, TimeUnit.SECONDS)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.kind").value("DRAFT"))
					.andExpect(jsonPath("$.draft.id").value(original.draft().id().toString()))
					.andExpect(jsonPath("$.draft.etag").value("\"draft:" + original.draft().id() + ":1\""))
					.andExpect(jsonPath("$.draft.columns[0].samples[0]").value("Ada"))
					.andExpect(jsonPath("$.draft.settings.mappings.fullNameTemplate").value("Dr {Name}"))
					.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("SKIP"))
					.andExpect(jsonPath("$.draft.mappingSamples.FULL_NAME[0]").value("Dr Ada"));
			mockMvc.perform(get("/api/user-import-workflow").session(session).with(localLogin()))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.draft.id").value(replacement.draft().id().toString()))
					.andExpect(jsonPath("$.draft.columns[0].samples[0]").value("Grace"))
					.andExpect(jsonPath("$.draft.settings.mappings.fullNameTemplate").isEmpty())
					.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("ERROR"));
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ControlledSessionConfiguration {

		@Bean
		@SessionScope
		ControlledWorkflowSession controlledWorkflowSession() {
			return new ControlledWorkflowSession();
		}
	}

	static class ControlledWorkflowSession extends UserImportWorkflowSession {

		private final AtomicReference<CaptureGate> nextCapture = new AtomicReference<>();

		void pauseNextCapture(CountDownLatch captured, CountDownLatch resume) {
			nextCapture.set(new CaptureGate(captured, resume));
		}

		@Override
		public Optional<StoredUserImportWorkflow> current(UUID actorId) {
			Optional<StoredUserImportWorkflow> snapshot = super.current(actorId);
			CaptureGate gate = nextCapture.getAndSet(null);
			if (gate != null) {
				gate.captured().countDown();
				try {
					if (!gate.resume().await(5, TimeUnit.SECONDS)) {
						throw new AssertionError("Discovery was not resumed after replacement");
					}
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
					throw new AssertionError("Discovery was interrupted", exception);
				}
			}
			return snapshot;
		}
	}

	private record CaptureGate(CountDownLatch captured, CountDownLatch resume) {
	}

	private record PreviewState(boolean valid, boolean confirmed, int currentRevision) {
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
