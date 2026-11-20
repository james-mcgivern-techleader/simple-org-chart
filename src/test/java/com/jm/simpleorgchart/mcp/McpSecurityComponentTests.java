package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.ForwardedHeaderFilter;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

@SpringBootTest(properties = {
		"app.mcp.enabled=true",
		"app.mcp.cursor-encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
		"app.mcp.clients[0].id=codex",
		"app.mcp.clients[0].token-digest=sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
		"app.mcp.clients[0].enabled=true",
		"app.mcp.clients[1].id=disabled-client",
		"app.mcp.clients[1].token-digest=sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
		"app.mcp.clients[1].enabled=false"
})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class McpSecurityComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private WebApplicationContext context;

	@Test
	void missingCredentialReceivesOnlyBearerChallenge() throws Exception {
		MvcResult result = assertChallenge(post("/mcp").secure(true));
		assertThat(result.getRequest().getSession(false)).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "Basic abc", "Bearer", "Bearer ", "Bearer abc extra", "Bearer a,b",
			"Bearer abc\t", "Bearer unknown-private-token", "Bearer test" })
	void invalidCredentialsReceiveIdenticalSafeChallenge(String authorization, CapturedOutput output) throws Exception {
		assertChallenge(post("/mcp").secure(true).header("Authorization", authorization));
		assertThat(output.getAll()).doesNotContain("unknown-private-token", "disabled-client",
				McpCredentialRegistryTests.ABC_DIGEST, McpCredentialRegistryTests.TEST_DIGEST);
	}

	@Test
	void duplicateAuthorizationHeadersAreRejected() throws Exception {
		assertChallenge(post("/mcp").secure(true).header("Authorization", "Bearer abc", "Bearer unknown"));
	}

	@Test
	void cookiesQueryAndBodyTokensCannotAuthenticate() throws Exception {
		assertChallenge(post("/mcp").secure(true).cookie(new Cookie("access_token", "abc"),
				new Cookie("JSESSIONID", "browser-session")).queryParam("access_token", "abc")
				.contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"abc\"}"));
	}

	@Test
	void oidcLoginCannotAuthenticateMcpOrItsSubpaths() throws Exception {
		assertChallenge(post("/mcp").secure(true).with(oidcLogin()));
		assertChallenge(get("/mcp/security-probe").secure(true).with(oidcLogin()));
	}

	@Test
	void validTokenInitializesActualMcpTransportWithoutCsrfOrHttpSession() throws Exception {
		MvcResult result = initializeMcp();
		assertThat(result.getRequest().getSession(false)).isNull();
	}

	@Test
	void streamingMcpResponseRetainsNoStore() throws Exception {
		String sessionId = initializeMcp().getResponse().getHeader("Mcp-Session-Id");
		assertThat(sessionId).isNotBlank();
		MvcResult stream = mockMvc.perform(get("/mcp").secure(true)
				.header("Authorization", "Bearer abc").header("Mcp-Session-Id", sessionId)
				.header("MCP-Protocol-Version", "2025-03-26").accept(MediaType.TEXT_EVENT_STREAM))
				.andExpect(status().isOk()).andReturn();
		try {
			assertThat(stream.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
			assertThat(stream.getRequest().getSession(false)).isNull();
		}
		finally {
			stream.getRequest().getAsyncContext().complete();
		}
	}

	private MvcResult initializeMcp() throws Exception {
		return mockMvc.perform(post("/mcp").secure(true).header("Authorization", "Bearer abc")
				.contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content("""
						{"jsonrpc":"2.0","id":1,"method":"initialize","params":{
						"protocolVersion":"2025-03-26","capabilities":{},
						"clientInfo":{"name":"boundary-test","version":"1"}}}
						"""))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("simple-org-chart")))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().doesNotExist("Set-Cookie"))
				.andReturn();
	}

	@Test
	void bearerPrincipalHasNoBrowserAuthoritiesAndIsNotSavedInExistingSession() throws Exception {
		MockHttpSession session = new MockHttpSession();
		mockMvc.perform(probe().session(session))
				.andExpect(status().isOk())
				.andExpect(content().json("""
						{"clientId":"codex","authorities":[],"credentialsAbsent":true}
						"""))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().doesNotExist("Set-Cookie"));
		assertThat(session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
		assertChallenge(get("/mcp/security-probe").secure(true).session(session));
	}

	@ParameterizedTest
	@ValueSource(strings = { "198.51.100.9", "127.0.0.1", "::1" })
	void insecureTransportIsRejectedByDefaultEvenForLoopback(String remote) throws Exception {
		assertChallenge(probe().secure(false).with(request -> { request.setRemoteAddr(remote); return request; }));
	}

	@Test
	void rawForwardingHeadersCannotClaimSecureTransportOrLoopback() throws Exception {
		assertChallenge(probe().secure(false)
				.header("X-Forwarded-Proto", "https").header("X-Forwarded-For", "127.0.0.1")
				.header("Forwarded", "for=127.0.0.1;proto=https")
				.with(request -> { request.setRemoteAddr("198.51.100.9"); return request; }));
	}

	@Test
	void externallyConfiguredForwardingFilterCanEstablishSecureTransport() throws Exception {
		MockMvc trustedProxyMvc = MockMvcBuilders.webAppContextSetup(context)
				.addFilters(new ForwardedHeaderFilter()).apply(springSecurity()).build();
		trustedProxyMvc.perform(probe().secure(false).header("X-Forwarded-Proto", "https")
				.with(request -> { request.setRemoteAddr("198.51.100.9"); return request; }))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "https://hostile.example.test", "null", "" })
	void anySuppliedOriginIsRejectedByDefault(String origin) throws Exception {
		assertChallenge(probe().header("Origin", origin));
	}

	private MvcResult assertChallenge(MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request)
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", "Bearer realm=\"simple-org-chart-mcp\""))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().doesNotExist("Location"))
				.andExpect(header().doesNotExist("Set-Cookie"))
				.andExpect(content().string(""))
				.andReturn();
	}

	private static MockHttpServletRequestBuilder probe() {
		return get("/mcp/security-probe").secure(true).header("Authorization", "Bearer abc");
	}

	@Nested
	@Import(ProbeConfiguration.class)
	@TestPropertySource(properties = {
			"app.mcp.allow-insecure-loopback=true",
			"app.mcp.allowed-origins[0]=https://allowed.example.test"
	})
	class ExplicitLocalPolicy {
		@Autowired
		private MockMvc localMvc;

		@ParameterizedTest
		@ValueSource(strings = { "127.0.0.1", "::1", "0:0:0:0:0:0:0:1" })
		void allowsActualLoopbackOnlyWhenEnabled(String remote) throws Exception {
			localMvc.perform(probe().secure(false).with(request -> { request.setRemoteAddr(remote); return request; }))
					.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
		}

		@ParameterizedTest
		@ValueSource(strings = { "198.51.100.9", "localhost", "127.0.0.1.attacker.test", "::ffff:198.51.100.9" })
		void doesNotPermitNonLoopbackOrHostnames(String remote) throws Exception {
			localMvc.perform(probe().secure(false).with(request -> { request.setRemoteAddr(remote); return request; }))
					.andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control", "no-store"));
		}

		@Test
		void acceptsExactAllowlistedOrigin() throws Exception {
			localMvc.perform(probe().header("Origin", "https://allowed.example.test"))
					.andExpect(status().isOk());
		}

		@ParameterizedTest
		@ValueSource(strings = { "https://allowed.example.test/", "https://ALLOWED.example.test", "http://allowed.example.test",
				"https://allowed.example.test:443", "https://allowed.example.test.attacker.test", "null", "" })
		void originMatchIsExact(String origin) throws Exception {
			localMvc.perform(probe().header("Origin", origin)).andExpect(status().isUnauthorized());
		}

		@Test
		void multipleOriginsAreRejected() throws Exception {
			localMvc.perform(probe().header("Origin", "https://allowed.example.test", "https://hostile.example.test"))
					.andExpect(status().isUnauthorized());
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ProbeConfiguration {
		@Bean
		RouterFunction<ServerResponse> securityProbe() {
			return RouterFunctions.route().GET("/mcp/security-probe", request -> {
				var authentication = SecurityContextHolder.getContext().getAuthentication();
				var principal = (McpClientPrincipal) authentication.getPrincipal();
				return ServerResponse.ok().body(Map.of("clientId", principal.clientId(),
						"authorities", authentication.getAuthorities(),
						"credentialsAbsent", authentication.getCredentials() == null));
			}).build();
		}
	}
}
