package com.jm.simpleorgchart.profilefield;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProfileFieldDefinitionRepository extends JpaRepository<ProfileFieldDefinition, UUID> {

	@Query("""
			SELECT definition
			FROM ProfileFieldDefinition definition
			WHERE definition.active = true
			ORDER BY definition.displayOrder, definition.id
			""")
	List<ProfileFieldDefinition> findAllActiveOrderByDisplayOrder();

	long countByOriginAndActive(ProfileFieldOrigin origin, boolean active);
}
