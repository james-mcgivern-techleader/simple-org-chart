package com.jm.simpleorgchart.orgimport;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.ApplicationSetup;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class OrganisationDataSnapshotReader {

	private final ApplicationSetupRepository applicationSetupRepository;
	private final UserRepository userRepository;
	private final TeamRepository teamRepository;
	private final JobRoleRepository jobRoleRepository;

	public OrganisationDataSnapshotReader(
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
	public RevisionedOrganisationDataSnapshot read() {
		ApplicationSetup setup = applicationSetupRepository.findSingletonForSnapshot()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		return new RevisionedOrganisationDataSnapshot(setup.getOrganisationRevision(), new OrganisationDataSnapshot(
				userRepository.findAllForImportSnapshot().stream().map(OrganisationDataSnapshotReader::person).toList(),
				teamRepository.findAllByOrderByIdAsc().stream()
						.map(team -> new OrganisationDataSnapshot.TeamSnapshot(
								team.getId(), team.getName(), team.getColour()))
						.toList(),
				jobRoleRepository.findAllByOrderByIdAsc().stream()
						.map(jobRole -> new OrganisationDataSnapshot.JobRoleSnapshot(jobRole.getId(), jobRole.getName()))
						.toList()));
	}

	@Transactional(readOnly = true)
	public long currentRevision() {
		return applicationSetupRepository.findSingleton()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"))
				.getOrganisationRevision();
	}

	private static OrganisationDataSnapshot.PersonSnapshot person(User user) {
		return new OrganisationDataSnapshot.PersonSnapshot(
				user.getId(), user.getFullName(), user.getEmail(), user.getManagerId(), user.getTeamId(),
				user.getJobRole() == null ? null : user.getJobRole().getId(), user.getSupplierName(), user.getRoles(),
				user.getOnboardingState());
	}
}
