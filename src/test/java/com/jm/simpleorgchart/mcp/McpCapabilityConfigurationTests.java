package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import io.modelcontextprotocol.server.McpAsyncServer;
import io.modelcontextprotocol.server.McpSyncServer;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.ai.mcp.server.common.autoconfigure.McpServerAutoConfiguration;
import org.springframework.ai.mcp.server.common.autoconfigure.McpServerJsonMapperAutoConfiguration;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerChangeNotificationProperties;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerProperties.ApiType;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerProperties.ServerProtocol;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerStreamableHttpProperties;
import org.springframework.ai.mcp.server.webmvc.autoconfigure.McpServerStreamableHttpWebMvcAutoConfiguration;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.web.servlet.function.RouterFunction;

class McpCapabilityConfigurationTests {

	private static final String VALID_KEY = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
	private static final String VALID_DIGEST = "sha256:" + "a".repeat(64);

	private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
			.withInitializer(new ConfigDataApplicationContextInitializer())
			.withConfiguration(AutoConfigurations.of(
					McpServerJsonMapperAutoConfiguration.class,
					McpServerStreamableHttpWebMvcAutoConfiguration.class,
					McpServerAutoConfiguration.class))
			.withUserConfiguration(McpServerConfiguration.class);

	@Test
	void mcpIsDisabledByDefault() {
		contextRunner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(McpSyncServer.class);
			assertThat(context).doesNotHaveBean(McpAsyncServer.class);
			assertThat(context).doesNotHaveBean(WebMvcStreamableServerTransportProvider.class);
			assertThat(context).doesNotHaveBean(RouterFunction.class);
		});
	}

	@Test
	void enablesOnlySyncToolsOnStreamableHttp() {
		contextRunner.withPropertyValues(validEnabledProperties()).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(McpSyncServer.class);
			assertThat(context).doesNotHaveBean(McpAsyncServer.class);
			assertThat(context).hasSingleBean(WebMvcStreamableServerTransportProvider.class);
			assertThat(context).hasSingleBean(RouterFunction.class);

			org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerProperties properties =
					context.getBean(
							org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerProperties.class);
			assertThat(properties.isEnabled()).isTrue();
			assertThat(properties.getName()).isEqualTo("simple-org-chart");
			assertThat(properties.getVersion()).isEqualTo("0.0.2-SNAPSHOT");
			assertThat(properties.getProtocol()).isEqualTo(ServerProtocol.STREAMABLE);
			assertThat(properties.getType()).isEqualTo(ApiType.SYNC);
			assertThat(properties.getCapabilities().isTool()).isTrue();
			assertThat(properties.getCapabilities().isResource()).isFalse();
			assertThat(properties.getCapabilities().isPrompt()).isFalse();
			assertThat(properties.getCapabilities().isCompletion()).isFalse();

			McpServerChangeNotificationProperties notifications =
					context.getBean(McpServerChangeNotificationProperties.class);
			assertThat(notifications.isToolChangeNotification()).isFalse();
			assertThat(notifications.isResourceChangeNotification()).isFalse();
			assertThat(notifications.isPromptChangeNotification()).isFalse();

			McpServerStreamableHttpProperties streamableHttp =
					context.getBean(McpServerStreamableHttpProperties.class);
			assertThat(streamableHttp.getMcpEndpoint()).isEqualTo("/mcp");
		});
	}

	private static String[] validEnabledProperties() {
		return new String[] {
				"app.mcp.enabled=true",
				"app.mcp.cursor-encryption-key=" + VALID_KEY,
				"app.mcp.clients[0].id=codex",
				"app.mcp.clients[0].token-digest=" + VALID_DIGEST,
				"app.mcp.clients[0].enabled=true"
		};
	}
}
