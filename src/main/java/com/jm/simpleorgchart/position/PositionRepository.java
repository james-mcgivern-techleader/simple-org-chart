package com.jm.simpleorgchart.position;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PositionRepository extends JpaRepository<Position, UUID> {

	List<Position> findAllByOrderByIdAsc();

	boolean existsByManagerPositionId(UUID managerPositionId);

	boolean existsByTeamId(UUID teamId);

	boolean existsByJobRoleId(UUID jobRoleId);
}
