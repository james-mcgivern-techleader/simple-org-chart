package com.jm.simpleorgchart.mcp;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "app.mcp", name = "enabled", havingValue = "true")
public class McpSecurityConfiguration {

	@Bean
	McpCredentialRegistry mcpCredentialRegistry(McpServerProperties properties) {
		return new McpCredentialRegistry(properties);
	}

	@Bean
	@Order(1)
	SecurityFilterChain mcpSecurityFilterChain(HttpSecurity http, McpServerProperties properties,
			McpCredentialRegistry credentials) throws Exception {
		AuthenticationEntryPoint entryPoint = (request, response, exception) -> {
			response.setStatus(401);
			response.setHeader("WWW-Authenticate", "Bearer realm=\"simple-org-chart-mcp\"");
		};
		http.securityMatcher("/mcp", "/mcp/**")
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
				.requestCache(AbstractHttpConfigurer::disable)
				.csrf(AbstractHttpConfigurer::disable)
				.cors(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.anonymous(AbstractHttpConfigurer::disable)
				.authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
				.exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(entryPoint)
						.accessDeniedHandler((request, response, exception) -> entryPoint.commence(request, response, null)))
				.headers(headers -> headers.cacheControl(cache -> cache.disable())
						// The SSE transport supplies no-cache; the boundary must enforce no-store even then.
						.addHeaderWriter((request, response) -> response.setHeader("Cache-Control", "no-store")))
				.addFilterBefore(new McpBearerAuthenticationFilter(credentials, entryPoint),
						UsernamePasswordAuthenticationFilter.class)
				.addFilterBefore(new McpTransportSecurityFilter(properties, entryPoint), McpBearerAuthenticationFilter.class);
		return http.build();
	}
}
