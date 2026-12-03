package com.jm.simpleorgchart.position;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.jobrole.JobRole;

@Entity
@Table(name = "org_position")
public class Position {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(name = "manager_position_id")
	private UUID managerPositionId;

	@Column(name = "team_id")
	private UUID teamId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "job_role_id", nullable = false)
	private JobRole jobRole;

	@Version
	@com.jm.simpleorgchart.history.MonotonicVersion(table="org_position")
	@Column(name = "row_version", nullable = false)
	private Long version;

	protected Position() {
	}

	private Position(UUID id, UUID managerPositionId, UUID teamId, JobRole jobRole) {
		this.id = Objects.requireNonNull(id, "Position ID is required");
		this.managerPositionId = managerPositionId;
		this.teamId = teamId;
		this.jobRole = Objects.requireNonNull(jobRole, "Job role is required");
	}

	public static Position create(UUID managerPositionId, UUID teamId, JobRole jobRole) {
		return new Position(UuidV7Generator.generate(), managerPositionId, teamId, jobRole);
	}

	public static Position imported(UUID id, UUID managerPositionId, UUID teamId, JobRole jobRole) {
		return new Position(id, managerPositionId, teamId, jobRole);
	}

	public void replaceDetails(UUID managerPositionId, UUID teamId, JobRole jobRole) {
		this.managerPositionId = managerPositionId;
		this.teamId = teamId;
		this.jobRole = Objects.requireNonNull(jobRole, "Job role is required");
	}

	public boolean hasEffectiveDetails(UUID managerPositionId, UUID teamId, JobRole jobRole) {
		JobRole requiredJobRole = Objects.requireNonNull(jobRole, "Job role is required");
		return Objects.equals(this.managerPositionId, managerPositionId)
				&& Objects.equals(this.teamId, teamId)
				&& Objects.equals(this.jobRole.getId(), requiredJobRole.getId());
	}

	public UUID getId() {
		return id;
	}

	public UUID getManagerPositionId() {
		return managerPositionId;
	}

	public UUID getTeamId() {
		return teamId;
	}

	public JobRole getJobRole() {
		return jobRole;
	}

	public long getVersion() {
		return version == null ? 0 : version;
	}
}
