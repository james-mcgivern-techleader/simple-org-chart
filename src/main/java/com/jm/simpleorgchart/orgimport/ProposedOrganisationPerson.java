package com.jm.simpleorgchart.orgimport;

import java.util.Set;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

/** Full effective person values; a null source index denotes a retained, omitted person. */
public record ProposedOrganisationPerson(
		OrganisationImportReference reference,
		Integer sourceIndex,
		String fullName,
		EmailAddress email,
		OrganisationImportReference manager,
		OrganisationImportReference team,
		OrganisationImportReference jobRole,
		String supplierName,
		Set<UserRole> roles,
		UserOnboardingState onboardingState) {

	public ProposedOrganisationPerson {
		roles = Set.copyOf(roles);
	}

	static ProposedOrganisationPerson retained(OrganisationDataSnapshot.PersonSnapshot person, Integer sourceIndex) {
		return new ProposedOrganisationPerson(existing(person.id()), sourceIndex, person.fullName(), person.email(),
				existing(person.managerId()), existing(person.teamId()), existing(person.jobRoleId()), person.supplierName(),
				person.roles(), person.onboardingState());
	}

	static OrganisationImportReference existing(java.util.UUID id) {
		return id == null ? null : new OrganisationImportReference.Existing(id);
	}
}
