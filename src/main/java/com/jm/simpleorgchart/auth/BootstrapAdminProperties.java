package com.jm.simpleorgchart.auth;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jm.simpleorgchart.user.EmailAddress;

@ConfigurationProperties("app.security")
public class BootstrapAdminProperties {

	private final Set<String> emails;

	public BootstrapAdminProperties(String bootstrapAdminEmails) {
		this.emails = parse(bootstrapAdminEmails);
	}

	public Set<String> emails() {
		return emails;
	}

	private static Set<String> parse(String configuredEmails) {
		if (configuredEmails == null || configuredEmails.isBlank()) {
			return Set.of();
		}
		LinkedHashSet<String> normalized = new LinkedHashSet<>();
		Arrays.stream(configuredEmails.split(",", -1)).forEach(value -> {
			try {
				normalized.add(EmailAddress.of(value).value());
			}
			catch (IllegalArgumentException ignored) {
				throw new IllegalArgumentException("app.security.bootstrap-admin-emails contains an invalid email");
			}
		});
		return Set.copyOf(normalized);
	}
}
