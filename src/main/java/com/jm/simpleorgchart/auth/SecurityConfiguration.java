package com.jm.simpleorgchart.auth;

import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.slf4j.LoggerFactory;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.setup.ApplicationSetupAuthorization;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.api.ImportEmptyBodyCsrfTokenRequestHandler;
import com.jm.simpleorgchart.importworkflow.ImportBoundaryFilter;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.userimport.UserImportConfirmationService;
import com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationService;

import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableConfigurationProperties(OidcClientProperties.class)
public class SecurityConfiguration {

	static final String REGISTRATION_ID = "simple-org-chart";

	@Bean
	ClientRegistrationRepository clientRegistrationRepository(OidcClientProperties properties) {
		ClientRegistration registration = ClientRegistration.withRegistrationId(REGISTRATION_ID)
				.clientId(properties.clientId())
				.clientSecret(properties.clientSecret())
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
				.redirectUri(properties.redirectUri())
				.scope(properties.scopes())
				.authorizationUri(properties.authorizationUri().toString())
				.tokenUri(properties.tokenUri().toString())
				.userInfoUri(properties.userInfoUri().toString())
				.userNameAttributeName("sub")
				.jwkSetUri(properties.jwkSetUri().toString())
				.issuerUri(properties.issuer().toString())
				.providerConfigurationMetadata(Map.of(
						"issuer", properties.issuer().toString(),
						"end_session_endpoint", properties.endSessionUri().toString()))
				.clientName("Simple Org Chart")
				.build();
		return new InMemoryClientRegistrationRepository(registration);
	}

	@Bean
	LocalOidcUserService localOidcUserService(AuthenticatedUserService authenticatedUserService) {
		return new LocalOidcUserService(new OidcUserService(), authenticatedUserService);
	}

	@Bean
	CookieCsrfTokenRepository csrfTokenRepository() {
		return CookieCsrfTokenRepository.withHttpOnlyFalse();
	}

	@Bean
	@Order(2)
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			LocalOidcUserService localOidcUserService,
			LocalUserAuthorization localUserAuthorization,
			ApplicationSetupAuthorization applicationSetupAuthorization,
			ClientRegistrationRepository clientRegistrationRepository,
			CookieCsrfTokenRepository csrfTokenRepository,
			JsonMapper jsonMapper) throws Exception {
		AuthenticationEntryPoint apiEntryPoint = (request, response, exception) -> {
			response.setStatus(HttpStatus.UNAUTHORIZED.value());
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			jsonMapper.writeValue(response.getOutputStream(), new ApiError(
					HttpStatus.UNAUTHORIZED.value(), "UNAUTHORIZED", "Authentication is required", request.getRequestURI()));
		};
		AccessDeniedHandler apiAccessDeniedHandler = (request, response, exception) -> {
			response.setStatus(HttpStatus.FORBIDDEN.value());
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			jsonMapper.writeValue(response.getOutputStream(), new ApiError(
					HttpStatus.FORBIDDEN.value(), "FORBIDDEN", "Access is denied", request.getRequestURI()));
		};
		PathPatternRequestMatcher apiRequest = PathPatternRequestMatcher.pathPattern("/api/**");
		AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();
		AccessDeniedHandler defaultAccessDeniedHandler = new AccessDeniedHandlerImpl();
		AccessDeniedHandler csrfAccessDeniedHandler = (request, response, exception) -> {
			if (!apiRequest.matches(request)) {
				defaultAccessDeniedHandler.handle(request, response, exception);
				return;
			}
			Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
			if (authentication == null || !authentication.isAuthenticated()
					|| trustResolver.isAnonymous(authentication)) {
				apiEntryPoint.commence(request, response,
						new InsufficientAuthenticationException("Authentication is required", exception));
				return;
			}
			apiAccessDeniedHandler.handle(request, response, exception);
		};

		OidcClientInitiatedLogoutSuccessHandler logoutSuccessHandler =
				new OidcClientInitiatedLogoutSuccessHandler(clientRegistrationRepository);
		logoutSuccessHandler.setPostLogoutRedirectUri("{baseUrl}/");

		http.authorizeHttpRequests(authorize -> authorize
				.requestMatchers(
						"/", "/index.html", "/assets/**", "/favicon.ico", "/favicon.svg", "/app-config.js", "/error",
						"/oauth2/**", "/login/**", "/v3/api-docs/**", "/api/session", "/api/csrf")
				.permitAll()
				.requestMatchers(
						HttpMethod.GET,
						"/users", "/users/**",
						"/teams", "/teams/**",
						"/job-roles", "/job-roles/**")
				.access((authentication, context) -> new AuthorizationDecision(
						localUserAuthorization.hasRole(authentication.get(), UserRole.ADMIN)))
				.requestMatchers("/api/setup/**")
				.access((authentication, context) -> new AuthorizationDecision(
						localUserAuthorization.isKnown(authentication.get())))
				.requestMatchers("/api/directory/**", "/api/position-options")
				.access((authentication, context) -> new AuthorizationDecision(
						applicationSetupAuthorization.canMutateNormally(authentication.get())
						&& localUserAuthorization.hasRole(authentication.get(), UserRole.USER)))
				.requestMatchers("/api/history", "/api/history/**")
				.access((authentication, context) -> new AuthorizationDecision(
						localUserAuthorization.hasRole(authentication.get(), UserRole.ADMIN)))
				.requestMatchers("/api/users", "/api/users/**", "/api/positions", "/api/positions/**",
						"/api/profile-field-definitions", "/api/profile-field-definitions/**")
				.access((authentication, context) -> new AuthorizationDecision(
						applicationSetupAuthorization.canRead(authentication.get())
						&& localUserAuthorization.hasRole(authentication.get(), UserRole.ADMIN)
						&& (context.getRequest().getMethod().equals("GET") || context.getRequest().getMethod().equals("HEAD")
							|| context.getRequest().getMethod().equals("OPTIONS")
							|| applicationSetupAuthorization.canMutateNormally(authentication.get()))))
				.requestMatchers(HttpMethod.GET, "/api/**")
				.access((authentication, context) -> new AuthorizationDecision(
						applicationSetupAuthorization.canRead(authentication.get())))
				.requestMatchers(HttpMethod.HEAD, "/api/**")
				.access((authentication, context) -> new AuthorizationDecision(
						applicationSetupAuthorization.canRead(authentication.get())))
				.requestMatchers(HttpMethod.OPTIONS, "/api/**")
				.access((authentication, context) -> new AuthorizationDecision(
						applicationSetupAuthorization.canRead(authentication.get())))
				.requestMatchers("/api/**")
				.access((authentication, context) -> new AuthorizationDecision(
						applicationSetupAuthorization.canMutateNormally(authentication.get())))
				.anyRequest().access((authentication, context) ->
						new AuthorizationDecision(localUserAuthorization.isKnown(authentication.get()))))
				.exceptionHandling(exceptions -> exceptions
						.defaultAuthenticationEntryPointFor(apiEntryPoint, apiRequest)
						.defaultAuthenticationEntryPointFor(
								new LoginUrlAuthenticationEntryPoint("/oauth2/authorization/" + REGISTRATION_ID),
								AnyRequestMatcher.INSTANCE)
						.accessDeniedHandler(csrfAccessDeniedHandler))
				.headers(headers -> headers.addHeaderWriter((request, response) -> {
					String path = request.getServletPath();
					if (path.isEmpty()) path = request.getRequestURI().substring(request.getContextPath().length());
					if (path.equals("/api/history") || path.startsWith("/api/history/")) response.setHeader("Cache-Control", "no-store");
				}))
				.csrf(csrf -> csrf.spa()
						.csrfTokenRepository(csrfTokenRepository)
						.csrfTokenRequestHandler(new ImportEmptyBodyCsrfTokenRequestHandler()))
				.oauth2Login(oauth2 -> oauth2
						.userInfoEndpoint(userInfo -> userInfo.oidcUserService(localOidcUserService))
						.failureHandler(new OidcAuthenticationFailureHandler()))
				.logout(logout -> logout
						.logoutSuccessHandler(logoutSuccessHandler)
						.invalidateHttpSession(true)
						.clearAuthentication(true)
						.deleteCookies("JSESSIONID", "XSRF-TOKEN"))
				.addFilterAfter(new ImportBoundaryFilter(localUserAuthorization, jsonMapper, type -> {
					Class<?> loggerType = type == ImportType.USERS
							? UserImportConfirmationService.class
							: OrganisationImportConfirmationService.class;
					String operation = type == ImportType.USERS
							? "user_import_confirmation"
							: "organisation_import_confirmation";
					LoggerFactory.getLogger(loggerType)
							.info("operation={} outcome=failed elapsedMs=0", operation);
				}), AuthorizationFilter.class);
		return http.build();
	}
}
