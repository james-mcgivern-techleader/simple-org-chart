package com.jm.simpleorgchart.userimport;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.ApplicationSetup;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class UserImportSnapshotReader {

	private final ApplicationSetupRepository applicationSetupRepository;
	private final UserRepository userRepository;
	private final TeamRepository teamRepository;
	private final JobRoleRepository jobRoleRepository;

	public UserImportSnapshotReader(
			ApplicationSetupRepository applicationSetupRepository,
			UserRepository userRepository,
			TeamRepository teamRepository,
			JobRoleRepository jobRoleRepository) {
		this.applicationSetupRepository = applicationSetupRepository;
		this.userRepository = userRepository;
		this.teamRepository = teamRepository;
		this.jobRoleRepository = jobRoleRepository;
	}

	// PostgreSQL rejects SELECT FOR SHARE when the JDBC transaction is marked read-only.
	@Transactional
	public RevisionedUserImportSnapshot read() {
		ApplicationSetup setup = applicationSetupRepository.findSingletonForSnapshot()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		List<ImportUserSnapshot> users = userRepository.findAllForImportSnapshot().stream()
				.map(UserImportSnapshotReader::copyUser)
				.toList();
		List<ImportTeamSnapshot> teams = teamRepository.findAllByOrderByIdAsc().stream()
				.map(UserImportSnapshotReader::copyTeam)
				.toList();
		List<ImportJobRoleSnapshot> jobRoles = jobRoleRepository.findAllByOrderByIdAsc().stream()
				.map(UserImportSnapshotReader::copyJobRole)
				.toList();

		return new RevisionedUserImportSnapshot(
				setup.getOrganisationRevision(),
				new UserImportSnapshot(users, teams, jobRoles));
	}

	@Transactional(readOnly = true)
	public long currentRevision() {
		return applicationSetupRepository.findSingleton()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"))
				.getOrganisationRevision();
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
