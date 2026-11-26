package com.jm.simpleorgchart.userimport;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.ApplicationSetup;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.UserRepository;

@Service
public class UserImportSnapshotReader {

	private final ApplicationSetupRepository applicationSetupRepository;
	private final UserRepository userRepository;
	private final com.jm.simpleorgchart.position.PositionRepository positionRepository;
	private final TeamRepository teamRepository;
	private final JobRoleRepository jobRoleRepository;

	public UserImportSnapshotReader(
			ApplicationSetupRepository applicationSetupRepository,
			UserRepository userRepository,
			com.jm.simpleorgchart.position.PositionRepository positionRepository,
			TeamRepository teamRepository,
			JobRoleRepository jobRoleRepository) {
		this.applicationSetupRepository = applicationSetupRepository;
		this.userRepository = userRepository;
		this.positionRepository = positionRepository;
		this.teamRepository = teamRepository;
		this.jobRoleRepository = jobRoleRepository;
	}

	// PostgreSQL rejects SELECT FOR SHARE when the JDBC transaction is marked read-only.
	@Transactional
	public RevisionedUserImportSnapshot read() {
		ApplicationSetup setup = applicationSetupRepository.findSingletonForSnapshot()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		return new RevisionedUserImportSnapshot(
				setup.getOrganisationRevision(),
				UserImportSnapshotProjector.project(
						userRepository.findAllForImportSnapshot(),
						positionRepository.findAllByOrderByIdAsc(),
						teamRepository.findAllByOrderByIdAsc(),
						jobRoleRepository.findAllByOrderByIdAsc()));
	}

	@Transactional(readOnly = true)
	public long currentRevision() {
		return applicationSetupRepository.findSingleton()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"))
				.getOrganisationRevision();
	}
}
