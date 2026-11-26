package com.jm.simpleorgchart.orgimport;

import java.util.UUID;
import java.util.Objects;
import static com.jm.simpleorgchart.orgimport.ProposedOrganisationPerson.existing;

/** Position identity and occupancy are independent of person replacement policy. */
public record ProposedOrganisationPosition(UUID id, Integer sourceIndex, UUID managerPositionId,
		OrganisationImportReference team, OrganisationImportReference jobRole, OrganisationImportReference occupant) {
	boolean hasSameValues(ProposedOrganisationPosition other) {
		return id.equals(other.id) && Objects.equals(managerPositionId, other.managerPositionId)
				&& Objects.equals(team, other.team) && Objects.equals(jobRole, other.jobRole) && Objects.equals(occupant, other.occupant);
	}

	static ProposedOrganisationPosition retained(OrganisationDataSnapshot.PositionSnapshot position, Integer sourceIndex) {
		return new ProposedOrganisationPosition(position.id(), sourceIndex, position.managerPositionId(),
				existing(position.teamId()), existing(position.jobRoleId()), existing(position.occupantId()));
	}
}
