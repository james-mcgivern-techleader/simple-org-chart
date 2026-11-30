package com.jm.simpleorgchart.directory;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class DirectorySearchRefreshService {
	private final EntityManager entities;
	private final NamedParameterJdbcTemplate jdbc;
	private final DirectorySearchProjector projector;
	private final OrganisationWriteGuard guard;
	public DirectorySearchRefreshService(EntityManager entities, NamedParameterJdbcTemplate jdbc,
			DirectorySearchProjector projector, OrganisationWriteGuard guard) {
		this.entities=entities; this.jdbc=jdbc; this.projector=projector; this.guard=guard;
	}
	public void refreshPerson(UUID personId) { refreshPeople(List.of(personId)); }
	public void refreshPeople(Collection<UUID> ids) {
		if (ids.isEmpty()) return;
		guard.lock(); entities.flush(); projector.refresh(ids);
	}
	public void refreshDefinition(UUID definitionId) {
		guard.lock(); entities.flush();
		var ids = jdbc.queryForList("SELECT person_id FROM person_custom_field_value WHERE definition_id=:id UNION "
			+ "SELECT person_id FROM person_field_visibility WHERE field_definition_id=:id UNION "
			+ "SELECT u.id FROM app_user u WHERE EXISTS (SELECT 1 FROM profile_field_definition d WHERE d.id=:id AND d.origin='SYSTEM')",
			Map.of("id", definitionId), UUID.class);
		projector.refresh(ids);
	}
	/** Includes reports at both the old and new position when a manager moves or disappears. */
	public void refreshPersonAndReports(UUID personId, UUID oldPositionId) {
		guard.lock(); entities.flush();
		var ids = jdbc.queryForList("SELECT id FROM app_user WHERE id=:id UNION SELECT u.id FROM app_user u "
			+ "JOIN org_position p ON p.id=u.position_id WHERE p.manager_position_id IN "
			+ "(SELECT position_id FROM app_user WHERE id=:id UNION SELECT cast(:old AS uuid))",
			new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("id", personId).addValue("old", oldPositionId), UUID.class);
		projector.refresh(ids);
	}
	public void refreshPosition(UUID id) { refreshPositions(List.of(id)); }
	public void refreshPositions(Collection<UUID> ids) {
		if (ids.isEmpty()) return;
		guard.lock(); entities.flush();
		projector.refresh(jdbc.queryForList("SELECT u.id FROM app_user u JOIN org_position p ON p.id=u.position_id "
			+ "WHERE p.id IN (:ids) OR p.manager_position_id IN (:ids)", Map.of("ids", ids), UUID.class));
	}
	public void refreshTeam(UUID id) { refreshStructure("team_id", id); }
	public void refreshJobRole(UUID id) { refreshStructure("job_role_id", id); }
	private void refreshStructure(String column, UUID id) {
		guard.lock(); entities.flush();
		projector.refresh(jdbc.queryForList("SELECT u.id FROM app_user u JOIN org_position p ON p.id=u.position_id WHERE p."
			+ column + "=:id", Map.of("id",id), UUID.class));
	}
	public void removePerson(UUID id) {
		guard.lock(); entities.flush();
		jdbc.update("DELETE FROM directory_person_search WHERE person_id=:id", Map.of("id",id));
	}
}
