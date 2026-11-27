package com.jm.simpleorgchart.api;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration(proxyBeanMethods = false)
@Profile("openapi")
public class BrowserOpenApiConfiguration {

	@Bean
	OpenAPI browserApiDescription() {
		return new OpenAPI().info(new Info()
				.title("Simple Org Chart Browser API")
				.version("1.0.0"));
	}

	@Bean
	GroupedOpenApi browserApi() {
		return GroupedOpenApi.builder()
				.group("browser-api")
				.pathsToMatch("/api/**")
				.pathsToExclude("/mcp/**", "/oauth2/**", "/login/**", "/logout")
				.build();
	}
}
