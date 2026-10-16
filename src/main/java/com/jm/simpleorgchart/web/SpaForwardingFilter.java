package com.jm.simpleorgchart.web;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class SpaForwardingFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		if (shouldForward(request)) {
			request.getRequestDispatcher("/index.html").forward(request, response);
			return;
		}

		filterChain.doFilter(request, response);
	}

	boolean shouldForward(HttpServletRequest request) {
		if (!"GET".equals(request.getMethod()) || isDispatcherForward(request) || !acceptsHtml(request)) {
			return false;
		}

		String path = contextRelativePath(request);
		if (path.contains("%") || path.contains(";") || "/".equals(path) || "/index.html".equals(path)
				|| "/api".equals(path) || path.startsWith("/api/")) {
			return false;
		}

		String lastSegment = path.substring(path.lastIndexOf('/') + 1);
		return !lastSegment.contains(".");
	}

	private boolean acceptsHtml(HttpServletRequest request) {
		String accept = request.getHeader(HttpHeaders.ACCEPT);
		if (!StringUtils.hasText(accept)) {
			return false;
		}

		try {
			List<MediaType> acceptedTypes = MediaType.parseMediaTypes(accept);
			return acceptedTypes.stream().anyMatch(MediaType.TEXT_HTML::isCompatibleWith);
		}
		catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private boolean isDispatcherForward(HttpServletRequest request) {
		return request.getDispatcherType() == DispatcherType.FORWARD
				|| request.getAttribute(RequestDispatcher.FORWARD_REQUEST_URI) != null;
	}

	private String contextRelativePath(HttpServletRequest request) {
		String path = request.getRequestURI();
		String contextPath = request.getContextPath();
		if (StringUtils.hasText(contextPath) && path.startsWith(contextPath)) {
			path = path.substring(contextPath.length());
		}
		return path.isEmpty() ? "/" : path;
	}
}
