package com.jm.simpleorgchart.mcp;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(McpServerProperties.class)
public class McpServerConfiguration {
}
