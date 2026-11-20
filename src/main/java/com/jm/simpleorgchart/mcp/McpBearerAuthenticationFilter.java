package com.jm.simpleorgchart.mcp;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

public final class McpBearerAuthenticationFilter extends OncePerRequestFilter {

	private static final Pattern BEARER_HEADER = Pattern.compile("(?i:Bearer) +(.+)");
	private final McpCredentialRegistry credentials;
	private final AuthenticationEntryPoint entryPoint;

	public McpBearerAuthenticationFilter(McpCredentialRegistry credentials, AuthenticationEntryPoint entryPoint) {
		this.credentials = credentials;
		this.entryPoint = entryPoint;
	}

	@Override
	protected boolean shouldNotFilterAsyncDispatch() {
		// Streamable HTTP completes SSE responses on a servlet redispatch with a fresh security context.
		return false;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		// Browser/session authentication never substitutes for a credential on this boundary.
		SecurityContextHolder.clearContext();
		Optional<McpClientPrincipal> principal = credentials.authenticate(bearerToken(request));
		if (principal.isEmpty()) {
			entryPoint.commence(request, response, new BadCredentialsException("Authentication is required"));
			return;
		}
		var context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal.get(), null, List.of()));
		SecurityContextHolder.setContext(context);
		chain.doFilter(request, response);
	}

	private static String bearerToken(HttpServletRequest request) {
		var headers = request.getHeaders("Authorization");
		if (!headers.hasMoreElements()) {
			return null;
		}
		String authorization = headers.nextElement();
		if (headers.hasMoreElements()) {
			return null;
		}
		Matcher matcher = BEARER_HEADER.matcher(authorization);
		return matcher.matches() ? matcher.group(1) : null;
	}
}
