package com.jm.simpleorgchart.userimport;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jm.simpleorgchart.user.EmailAddress;

public final class ProposedOrganisation {

	private final List<ProposedUser> users;
	private final Map<UserImportReference, ProposedUser> byReference;
	private final Map<EmailAddress, ProposedUser> byEmail;

	public ProposedOrganisation(List<ProposedUser> users) {
		this.users = List.copyOf(users);
		Map<UserImportReference, ProposedUser> references = new HashMap<>();
		Map<EmailAddress, ProposedUser> emails = new HashMap<>();
		for (ProposedUser user : this.users) {
			references.put(user.reference(), user);
			emails.put(user.email(), user);
		}
		byReference = Map.copyOf(references);
		byEmail = Map.copyOf(emails);
	}

	public List<ProposedUser> users() {
		return users;
	}

	public Optional<ProposedUser> findByReference(UserImportReference reference) {
		return Optional.ofNullable(byReference.get(reference));
	}

	public Optional<ProposedUser> findByEmail(EmailAddress email) {
		return Optional.ofNullable(byEmail.get(email));
	}

	@Override
	public boolean equals(Object other) {
		return this == other || other instanceof ProposedOrganisation organisation && users.equals(organisation.users);
	}

	@Override
	public int hashCode() {
		return users.hashCode();
	}
}
