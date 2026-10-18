package com.jm.simpleorgchart.auth;

import com.jm.simpleorgchart.user.EmailAddress;

import org.springframework.stereotype.Component;

@Component
public class BootstrapAdminPolicy {
	private final BootstrapAdminProperties properties;

	public BootstrapAdminPolicy(BootstrapAdminProperties properties) {
		this.properties = properties;
	}

	public boolean isBootstrapAdmin(EmailAddress email) {
		return properties.emails().contains(email.value());
	}
}
