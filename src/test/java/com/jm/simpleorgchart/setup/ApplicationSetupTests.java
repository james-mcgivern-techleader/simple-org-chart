package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ApplicationSetupTests {

	@Test
	void newSingletonStartsAtRevisionZeroAndAdvancesMonotonically() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();

		assertThat(setup.getOrganisationRevision()).isZero();
		assertThatThrownBy(setup::advanceOrganisationRevision).isInstanceOf(IllegalStateException.class);
		setup.claim(UUID.randomUUID());
		setup.recordJobRole(UUID.randomUUID());
		setup.skipTeam();
		setup.complete();
		setup.advanceOrganisationRevision();
		assertThat(setup.getOrganisationRevision()).isEqualTo(1);
		setup.advanceOrganisationRevision();
		assertThat(setup.getOrganisationRevision()).isEqualTo(2);
	}

	@Test
	void revisionOverflowFailsInsteadOfWrapping() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(UUID.randomUUID());
		setup.recordJobRole(UUID.randomUUID());
		setup.skipTeam();
		setup.complete();
		ReflectionTestUtils.setField(setup, "organisationRevision", Long.MAX_VALUE);

		assertThatThrownBy(setup::advanceOrganisationRevision).isInstanceOf(ArithmeticException.class);
		assertThat(setup.getOrganisationRevision()).isEqualTo(Long.MAX_VALUE).isNotNegative();
	}

	@Test
	void claimsOnlyAnUnclaimedSetup() {
		UUID ownerId = UUID.randomUUID();
		ApplicationSetup setup = ApplicationSetup.unclaimed();

		setup.claim(ownerId);

		assertThat(setup.getId()).isEqualTo(1);
		assertThat(setup.getOwnerUserId()).isEqualTo(ownerId);
		assertThat(setup.getStep()).isEqualTo(SetupStep.JOB_ROLE);
		assertThat(setup.getJobRoleId()).isNull();
		assertThat(setup.getTeamId()).isNull();
		assertThatThrownBy(() -> setup.claim(UUID.randomUUID()))
				.isInstanceOf(SetupStepConflictException.class);
		assertThat(setup.getOwnerUserId()).isEqualTo(ownerId);
	}

	@Test
	void enforcesStepOrder() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		UUID jobRoleId = UUID.randomUUID();

		assertThatThrownBy(() -> setup.recordJobRole(jobRoleId))
				.isInstanceOf(SetupStepConflictException.class);
		setup.claim(UUID.randomUUID());
		assertThatThrownBy(() -> setup.recordTeam(UUID.randomUUID()))
				.isInstanceOf(SetupStepConflictException.class);
		setup.recordJobRole(jobRoleId);
		assertThat(setup.getJobRoleId()).isEqualTo(jobRoleId);
		assertThat(setup.getStep()).isEqualTo(SetupStep.TEAM);
		assertThatThrownBy(() -> setup.recordJobRole(UUID.randomUUID()))
				.isInstanceOf(SetupStepConflictException.class);
	}

	@Test
	void recordsTeamOrExplicitSkip() {
		UUID teamId = UUID.randomUUID();
		ApplicationSetup withTeam = readyForTeam();
		ApplicationSetup withoutTeam = readyForTeam();

		withTeam.recordTeam(teamId);
		withoutTeam.skipTeam();

		assertThat(withTeam.getTeamId()).isEqualTo(teamId);
		assertThat(withTeam.getStep()).isEqualTo(SetupStep.PROFILE);
		assertThat(withoutTeam.getTeamId()).isNull();
		assertThat(withoutTeam.getStep()).isEqualTo(SetupStep.PROFILE);
	}

	@Test
	void cannotCompleteBeforeProfile() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(UUID.randomUUID());

		assertThatThrownBy(setup::complete).isInstanceOf(SetupStepConflictException.class);
		setup.recordJobRole(UUID.randomUUID());
		assertThatThrownBy(setup::complete).isInstanceOf(SetupStepConflictException.class);
		setup.skipTeam();

		setup.complete();

		assertThat(setup.getStep()).isEqualTo(SetupStep.COMPLETE);
		assertThatThrownBy(setup::complete).isInstanceOf(SetupStepConflictException.class);
	}

	private static ApplicationSetup readyForTeam() {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(UUID.randomUUID());
		setup.recordJobRole(UUID.randomUUID());
		return setup;
	}
}
