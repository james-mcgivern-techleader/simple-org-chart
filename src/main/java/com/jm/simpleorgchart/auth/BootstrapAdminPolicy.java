package com.jm.simpleorgchart.auth;

import com.jm.simpleorgchart.user.EmailAddress;

import org.springframework.stereotype.Component;

@Component
public class BootstrapAdminPolicy {

	public boolean isBootstrapAdmin(EmailAddress email) {
		return false;
	}
}
