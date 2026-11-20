package com.jm.simpleorgchart.mcp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class McpCredentialRegistry {

	private static final Pattern BEARER_TOKEN = Pattern.compile("[A-Za-z0-9._~+/-]+=*");
	private final List<Credential> credentials;

	public McpCredentialRegistry(McpServerProperties properties) {
		credentials = properties.clients().stream()
				.map(client -> new Credential(new McpClientPrincipal(client.id()),
						HexFormat.of().parseHex(client.tokenDigest().substring("sha256:".length())), client.enabled()))
				.toList();
	}

	public Optional<McpClientPrincipal> authenticate(String rawToken) {
		if (rawToken == null || !BEARER_TOKEN.matcher(rawToken).matches()) {
			return Optional.empty();
		}
		byte[] presentedDigest = sha256(rawToken);
		int matchedIndex = -1;
		for (int index = 0; index < credentials.size(); index++) {
			Credential credential = credentials.get(index);
			// Compare every digest, including disabled entries, before selecting the principal.
			boolean matches = MessageDigest.isEqual(presentedDigest, credential.digest());
			if (matches & credential.enabled()) {
				matchedIndex = index;
			}
		}
		return matchedIndex < 0 ? Optional.empty() : Optional.of(credentials.get(matchedIndex).principal());
	}

	private static byte[] sha256(String rawToken) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	private record Credential(McpClientPrincipal principal, byte[] digest, boolean enabled) {
	}
}
