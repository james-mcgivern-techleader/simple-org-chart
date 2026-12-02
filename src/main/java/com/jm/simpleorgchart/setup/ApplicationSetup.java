package com.jm.simpleorgchart.setup;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "application_setup")
public class ApplicationSetup {

	public static final int SINGLETON_ID = 1;

	@Id
	@Column(nullable = false, updatable = false)
	private Integer id;

	@Column(name = "organisation_revision", nullable = false)
	private long organisationRevision;

	@Column(name = "owner_user_id")
	private UUID ownerUserId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 32)
	private SetupStep step;

	@Column(name = "job_role_id")
	private UUID jobRoleId;

	@Column(name = "team_id")
	private UUID teamId;

	protected ApplicationSetup() {
	}

	private ApplicationSetup(Integer id, UUID ownerUserId, SetupStep step, UUID jobRoleId, UUID teamId) {
		this.id = id;
		this.ownerUserId = ownerUserId;
		this.step = step;
		this.jobRoleId = jobRoleId;
		this.teamId = teamId;
	}

	public static ApplicationSetup unclaimed() {
		return new ApplicationSetup(SINGLETON_ID, null, SetupStep.UNCLAIMED, null, null);
	}

	public void claim(UUID userId) {
		requireStep(SetupStep.UNCLAIMED);
		ownerUserId = Objects.requireNonNull(userId, "Setup owner is required");
		step = SetupStep.JOB_ROLE;
	}

	public void recordJobRole(UUID id) {
		requireStep(SetupStep.JOB_ROLE);
		jobRoleId = Objects.requireNonNull(id, "Job role is required");
		step = SetupStep.TEAM;
	}

	public void recordTeam(UUID id) {
		requireStep(SetupStep.TEAM);
		teamId = Objects.requireNonNull(id, "Team is required");
		step = SetupStep.PROFILE;
	}

	public void skipTeam() {
		requireStep(SetupStep.TEAM);
		teamId = null;
		step = SetupStep.PROFILE;
	}

	public void complete() {
		requireStep(SetupStep.PROFILE);
		step = SetupStep.COMPLETE;
	}

	public Integer getId() {
		return id;
	}

	public UUID getOwnerUserId() {
		return ownerUserId;
	}

	public long getOrganisationRevision() {
		return organisationRevision;
	}

	void advanceOrganisationRevision() {
		if (step != SetupStep.COMPLETE) throw new IllegalStateException("Incomplete setup must remain at revision zero");
		organisationRevision = Math.incrementExact(organisationRevision);
	}

	public SetupStep getStep() {
		return step;
	}

	public UUID getJobRoleId() {
		return jobRoleId;
	}

	public UUID getTeamId() {
		return teamId;
	}

	private void requireStep(SetupStep expected) {
		if (step != expected) {
			throw new SetupStepConflictException(expected, step);
		}
	}
}
