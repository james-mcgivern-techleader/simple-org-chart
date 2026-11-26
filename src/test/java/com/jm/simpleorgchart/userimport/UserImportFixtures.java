package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.USER;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;

final class UserImportFixtures {

	static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	static final UUID TEAM_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
	static final UUID JOB_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");

	private UserImportFixtures() {
	}

	static StoredPerson completeUser(UUID jobRoleId) {
		return new StoredPerson(ACTOR_ID, "Actor", EmailAddress.of("actor@example.com"), null, TEAM_ID,
				jobRoleId, null, Set.of(USER), UserOnboardingState.COMPLETE);
	}

	static StoredPerson provisionedUser(UUID jobRoleId) {
		return new StoredPerson(ACTOR_ID, "Actor", EmailAddress.of("actor@example.com"), null, TEAM_ID,
				jobRoleId, null, Set.of(USER), UserOnboardingState.PROVISIONED);
	}

	static UserImportSnapshot snapshotWith(StoredPerson user) {
		return ImportTestFixtures.snapshot(List.of(user), List.of(new ImportTeamSnapshot(TEAM_ID, "Engineering", "#112233")),
				List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer")));
	}

	static UserImportRequest requestWith(byte[] csvBytes) {
		return new UserImportRequest(csvBytes,
				new UserImportMappings("{{full_name}}", "{{email}}", "{{job_role}}", null, null, null, null),
				ExistingEmailStrategy.ERROR, ACTOR_ID, snapshotWith(completeUser(JOB_ROLE_ID)));
	}
}
