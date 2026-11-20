package com.jm.simpleorgchart.mcp;

import java.security.SecureRandom;
import java.time.Clock;

import org.springframework.ai.mcp.customizer.McpSyncServerCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(McpServerProperties.class)
public class McpServerConfiguration {

	@Bean
	@Primary
	@ConditionalOnProperty(prefix = "app.mcp", name = "enabled", havingValue = "true")
	McpSyncServerCustomizer mcpToolContractCustomizer() {
		// The catalog/facade validate every input inside the safe error/audit boundary. SDK validation
		// runs before it and returns schema diagnostics instead of our stable structured errors.
		// Preserve Spring AI's servlet immediate execution so the authenticated principal stays local.
		return specification -> specification.validateToolInputs(false).immediateExecution(true);
	}

	@Bean
	@ConditionalOnProperty(prefix = "app.mcp", name = "enabled", havingValue = "true")
	McpCursorCodec mcpCursorCodec(McpServerProperties properties) {
		return new McpCursorCodec(properties.cursorEncryptionKey(), properties.cursorTtl(),
				Clock.systemUTC(), new SecureRandom());
	}
}
