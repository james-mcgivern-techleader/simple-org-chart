package com.jm.simpleorgchart.position;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.jm.simpleorgchart.user.EmailAddress;

public interface PositionRepository extends JpaRepository<Position, UUID> {

	List<Position> findAllByOrderByIdAsc();

	@Query("""
			SELECT
			  p.id AS id,
			  p.managerPositionId AS managerPositionId,
			  p.teamId AS teamId,
			  p.jobRole.id AS jobRoleId,
			  u.id AS occupantId,
			  u.fullName AS occupantFullName,
			  u.email AS occupantEmail
			FROM Position p
			LEFT JOIN User u ON u.positionId = p.id
			ORDER BY p.id
			""")
	List<PositionListProjection> findAllWithOccupantOrderById();

	@Query("SELECT p.id FROM Position p WHERE p.managerPositionId = :managerPositionId ORDER BY p.id")
	List<UUID> findReportIdsByManagerPositionId(UUID managerPositionId);

	boolean existsByManagerPositionId(UUID managerPositionId);

	boolean existsByTeamId(UUID teamId);

	boolean existsByJobRoleId(UUID jobRoleId);

	interface PositionListProjection {

		UUID getId();

		UUID getManagerPositionId();

		UUID getTeamId();

		UUID getJobRoleId();

		UUID getOccupantId();

		String getOccupantFullName();

		EmailAddress getOccupantEmail();
	}
}
