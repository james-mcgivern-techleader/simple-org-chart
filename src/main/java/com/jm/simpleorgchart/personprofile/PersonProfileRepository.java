package com.jm.simpleorgchart.personprofile;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonProfileRepository extends JpaRepository<PersonProfile, UUID> {

	/** Reserve a distinct ETag generation for a profile removed by undo, without creating a row. */
	@Query(value = "SELECT coalesce((SELECT deleted_version FROM organisation_history_entity_version WHERE entity_type='person_profile' AND entity_id=:personId),-1)+1", nativeQuery = true)
	long absentVersion(@Param("personId") UUID personId);

	@Modifying
	@Query(value = "INSERT INTO person_profile_skill (person_id, display_order, value) VALUES (:personId, :displayOrder, :value)", nativeQuery = true)
	int addSkill(@Param("personId") UUID personId, @Param("displayOrder") int displayOrder, @Param("value") String value);
}
