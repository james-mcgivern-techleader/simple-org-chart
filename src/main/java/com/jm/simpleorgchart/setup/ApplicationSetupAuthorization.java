package com.jm.simpleorgchart.setup;

import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;

@Component("applicationSetupAuthorization")
public class ApplicationSetupAuthorization {

	private final ApplicationSetupService setupService;
	private final LocalUserAuthorization localUsers;

	public ApplicationSetupAuthorization(
			ApplicationSetupService setupService,
			LocalUserAuthorization localUsers) {
		this.setupService = setupService;
		this.localUsers = localUsers;
	}

	public boolean canRead(Authentication authentication) {
		if (!localUsers.isKnown(authentication)) {
			return false;
		}
		if (setupService.isComplete()) {
			return true;
		}
		return status(authentication).map(value -> value.access() == SetupAccess.OWNER).orElse(false);
	}

	public boolean canMutateNormally(Authentication authentication) {
		return localUsers.isKnown(authentication) && setupService.isComplete();
	}

	public boolean canRunSetup(Authentication authentication) {
		return localUsers.isKnown(authentication)
				&& status(authentication).map(value -> value.access() == SetupAccess.OWNER).orElse(false);
	}

	private Optional<SetupStatus> status(Authentication authentication) {
		LocalOidcUser principal = (LocalOidcUser) authentication.getPrincipal();
		return setupService.statusFor(principal.localUserId());
	}
}
