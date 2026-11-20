package com.jm.simpleorgchart.mcp;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

public final class McpTransportSecurityFilter extends OncePerRequestFilter {

	private final boolean allowInsecureLoopback;
	private final Set<String> allowedOrigins;
	private final AuthenticationEntryPoint entryPoint;

	public McpTransportSecurityFilter(McpServerProperties properties, AuthenticationEntryPoint entryPoint) {
		allowInsecureLoopback = properties.allowInsecureLoopback();
		allowedOrigins = properties.allowedOrigins().stream().map(URI::toString).collect(Collectors.toUnmodifiableSet());
		this.entryPoint = entryPoint;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		// Forwarding trust belongs to the deployment's servlet/container strategy, never to raw headers here.
		boolean secureTransport = request.isSecure()
				|| (allowInsecureLoopback && isLoopback(request.getRemoteAddr()));
		if (!secureTransport || !originAllowed(request)) {
			entryPoint.commence(request, response, new InsufficientAuthenticationException("Authentication is required"));
			return;
		}
		chain.doFilter(request, response);
	}

	private boolean originAllowed(HttpServletRequest request) {
		var origins = request.getHeaders("Origin");
		if (!origins.hasMoreElements()) {
			return true;
		}
		String origin = origins.nextElement();
		return !origins.hasMoreElements() && allowedOrigins.contains(origin);
	}

	private static boolean isLoopback(String remoteAddress) {
		if (remoteAddress == null) {
			return false;
		}
		try {
			// Literal parsing does no DNS lookup and cannot accept a hostname claiming to be local.
			return InetAddress.ofLiteral(remoteAddress).isLoopbackAddress();
		}
		catch (IllegalArgumentException exception) {
			return false;
		}
	}
}
