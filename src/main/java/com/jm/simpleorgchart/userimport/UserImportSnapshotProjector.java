package com.jm.simpleorgchart.userimport;

import java.util.List;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.User;

/** Copies organisation entities into the immutable import-domain projection. */
public final class UserImportSnapshotProjector {

	private UserImportSnapshotProjector() {
	}

	public static UserImportSnapshot project(List<User> users, List<Team> teams, List<JobRole> jobRoles) {
		return new UserImportSnapshot(
				users.stream().map(UserImportSnapshotProjector::copyUser).toList(),
				teams.stream().map(UserImportSnapshotProjector::copyTeam).toList(),
				jobRoles.stream().map(UserImportSnapshotProjector::copyJobRole).toList());
	}

	private static ImportUserSnapshot copyUser(User user) {
		return new ImportUserSnapshot(
				user.getId(),
				user.getFullName(),
				user.getEmail(),
				user.getManagerId(),
				user.getTeamId(),
				user.getJobRole() == null ? null : user.getJobRole().getId(),
				user.getSupplierName(),
				user.getRoles(),
				user.getOnboardingState());
	}

	private static ImportTeamSnapshot copyTeam(Team team) {
		return new ImportTeamSnapshot(team.getId(), team.getName(), team.getColour());
	}

	private static ImportJobRoleSnapshot copyJobRole(JobRole jobRole) {
		return new ImportJobRoleSnapshot(jobRole.getId(), jobRole.getName());
	}
}
