package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.jm.simpleorgchart.user.*;

/** Paired fixtures keep people and their structural positions explicit in tests. */
final class ImportTestFixtures {
    static User createUser(com.jm.simpleorgchart.position.PositionRepository positions, String name, EmailAddress email, UUID managerUserId, UUID team, com.jm.simpleorgchart.jobrole.JobRole role, Set<UserRole> roles) {
        return createUser(positions, name, email, managerUserId, team, role, null, roles);
    }
    static User createUser(com.jm.simpleorgchart.position.PositionRepository positions, String name, EmailAddress email, UUID managerUserId, UUID team, com.jm.simpleorgchart.jobrole.JobRole role, String supplier, Set<UserRole> roles) {
        User user = User.create(name, email, new UUID(0, 1), supplier, roles);
        UUID position = positionId(user.getId());
        positions.saveAndFlush(com.jm.simpleorgchart.position.Position.imported(position, positionId(managerUserId), team, role));
        user.assignPosition(position);
        return user;
    }
    static UUID positionId(UUID userId) { return userId == null ? null : new UUID(userId.getMostSignificantBits() ^ 0x1000000000000000L, userId.getLeastSignificantBits()); }
    static PositionImportReference positionRef(UserImportReference user) {
        if (user == null) return null;
        return user instanceof UserImportReference.Existing e ? new PositionImportReference.Existing(positionId(e.id())) : new PositionImportReference.Proposed(((UserImportReference.Proposed) user).email());
    }
    record StoredPerson(UUID id, String fullName, EmailAddress email, UUID managerId, UUID teamId, UUID jobRoleId, String supplierName, Set<UserRole> roles, UserOnboardingState onboardingState) {
        StoredPerson { if (roles == null) throw new IllegalArgumentException(); roles = Set.copyOf(roles); }
        ImportUserSnapshot person() { return new ImportUserSnapshot(id, fullName, email, jobRoleId == null ? null : positionId(id), supplierName, roles, onboardingState); }
        ImportPositionSnapshot position() { return jobRoleId == null ? null : new ImportPositionSnapshot(positionId(id), positionId(managerId), teamId, jobRoleId); }
    }
    record PlannedPerson(UserImportReference reference, Long sourceRecord, String fullName, EmailAddress email, UserImportReference manager, TeamImportReference team, JobRoleImportReference jobRole, String supplierName, Set<UserRole> roles, UserOnboardingState onboardingState) {
        ProposedUser person() { return new ProposedUser(reference, sourceRecord, fullName, email, jobRole == null ? null : positionRef(reference), supplierName, roles, onboardingState); }
        ProposedPosition position() { return jobRole == null ? null : new ProposedPosition(positionRef(reference), sourceRecord, positionRef(manager), team, jobRole); }
    }
    static UserImportSnapshot snapshot(List<StoredPerson> users, List<ImportTeamSnapshot> teams, List<ImportJobRoleSnapshot> roles) {
        return new UserImportSnapshot(users.stream().map(StoredPerson::person).toList(), users.stream().map(StoredPerson::position).filter(java.util.Objects::nonNull).toList(), teams, roles);
    }
    static ProposedOrganisation organisation(List<PlannedPerson> users) {
        return new ProposedOrganisation(users.stream().map(PlannedPerson::person).toList(), users.stream().map(PlannedPerson::position).filter(java.util.Objects::nonNull).toList());
    }
    static UserImportProposal proposal(ProposedOrganisation organisation, List<ProposedJobRole> roles, List<ProposedTeam> teams, List<PlannedPerson> added, List<PlannedPerson> replaced) {
        return new UserImportProposal(organisation, roles, teams, added.stream().map(PlannedPerson::person).toList(), replaced.stream().map(PlannedPerson::person).toList());
    }
}
