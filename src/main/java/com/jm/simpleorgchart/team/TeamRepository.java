package com.jm.simpleorgchart.team;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TeamRepository extends JpaRepository<Team, UUID> {

	boolean existsByNameIgnoreCase(String name);

	boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

	@Query("""
			SELECT t
			FROM Team t
			WHERE LOWER(t.name) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '!'
			ORDER BY LOWER(t.name), t.id
			""")
	List<Team> searchByName(String escapedQuery);

	@Query("""
			SELECT t AS team, COUNT(u) AS teamSize
			FROM Team t
			LEFT JOIN Position p ON p.teamId = t.id
			LEFT JOIN User u ON u.positionId = p.id
			GROUP BY t
			ORDER BY t.id
			""")
	List<TeamSizeProjection> findAllWithTeamSize();

	List<Team> findAllByOrderByIdAsc();

	interface TeamSizeProjection {

		Team getTeam();

		long getTeamSize();
	}
}
