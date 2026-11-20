package com.jm.simpleorgchart.mcp;

import java.security.SecureRandom;
import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(McpServerProperties.class)
public class McpServerConfiguration {

	@Bean
	@ConditionalOnProperty(prefix = "app.mcp", name = "enabled", havingValue = "true")
	McpCursorCodec mcpCursorCodec(McpServerProperties properties) {
		return new McpCursorCodec(properties.cursorEncryptionKey(), properties.cursorTtl(),
				Clock.systemUTC(), new SecureRandom());
	}
}
