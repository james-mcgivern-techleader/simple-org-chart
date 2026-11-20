package com.jm.simpleorgchart.mcp;

import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.mcp")
public record McpServerProperties(
		@DefaultValue("false") boolean enabled,
		@DefaultValue("false") boolean allowInsecureLoopback,
		@DefaultValue("15m") Duration cursorTtl,
		String cursorEncryptionKey,
		Set<URI> allowedOrigins,
		List<ClientCredential> clients) {

	private static final Duration MINIMUM_CURSOR_TTL = Duration.ofMinutes(1);
	private static final Duration MAXIMUM_CURSOR_TTL = Duration.ofHours(24);
	private static final Pattern CLIENT_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
	private static final Pattern TOKEN_DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");

	public McpServerProperties {
		allowedOrigins = allowedOrigins == null ? Set.of() : Set.copyOf(allowedOrigins);
		clients = clients == null ? List.of() : List.copyOf(clients);
		cursorEncryptionKey = normalizeOptional(cursorEncryptionKey);

		if (cursorTtl == null || cursorTtl.compareTo(MINIMUM_CURSOR_TTL) < 0
				|| cursorTtl.compareTo(MAXIMUM_CURSOR_TTL) > 0) {
			throw new IllegalArgumentException("app.mcp.cursor-ttl must be between 1 minute and 24 hours");
		}

		if (enabled) {
			validateEncryptionKey(cursorEncryptionKey);
			validateClients(clients);
		}
	}

	private static String normalizeOptional(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static void validateEncryptionKey(String encryptionKey) {
		if (encryptionKey == null) {
			throw new IllegalArgumentException("app.mcp.cursor-encryption-key is required when MCP is enabled");
		}
		byte[] decoded;
		try {
			decoded = Base64.getUrlDecoder().decode(encryptionKey);
		}
		catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException(
					"app.mcp.cursor-encryption-key must be a Base64URL value that decodes to exactly 32 bytes");
		}
		if (decoded.length != 32) {
			throw new IllegalArgumentException("app.mcp.cursor-encryption-key must decode to exactly 32 bytes");
		}
	}

	private static void validateClients(List<ClientCredential> clients) {
		Set<String> ids = new HashSet<>();
		Set<String> tokenDigests = new HashSet<>();
		boolean enabledClient = false;

		for (ClientCredential client : clients) {
			if (client == null || client.id() == null || !CLIENT_ID.matcher(client.id()).matches()) {
				throw new IllegalArgumentException(
						"app.mcp client id must contain 1 to 64 letters, digits, dots, underscores, or hyphens");
			}
			if (client.tokenDigest() == null || !TOKEN_DIGEST.matcher(client.tokenDigest()).matches()) {
				throw new IllegalArgumentException(
						"app.mcp client token digest must use sha256: followed by 64 lowercase hexadecimal characters");
			}
			if (!ids.add(client.id())) {
				throw new IllegalArgumentException("app.mcp clients contain a duplicate client id");
			}
			if (!tokenDigests.add(client.tokenDigest())) {
				throw new IllegalArgumentException("app.mcp clients contain a duplicate token digest");
			}
			enabledClient |= client.enabled();
		}

		if (!enabledClient) {
			throw new IllegalArgumentException("app.mcp requires at least one enabled client when MCP is enabled");
		}
	}

	@Override
	public String toString() {
		return "McpServerProperties[enabled=" + enabled + ", allowInsecureLoopback=" + allowInsecureLoopback
				+ ", cursorTtl=" + cursorTtl + ", allowedOrigins=" + allowedOrigins + ", clients=" + clients + "]";
	}

	public record ClientCredential(String id, String tokenDigest, @DefaultValue("false") boolean enabled) {

		@Override
		public String toString() {
			return "ClientCredential[id=" + id + ", enabled=" + enabled + "]";
		}
	}
}
