package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonFieldVisibilityRepository extends JpaRepository<PersonFieldVisibility, UUID> {

	List<PersonFieldVisibility> findAllByPersonId(UUID personId);
	List<PersonFieldVisibility> findAllByFieldDefinitionId(UUID fieldDefinitionId);

	void deleteByPersonId(UUID personId);

	void deleteByFieldDefinitionId(UUID fieldDefinitionId);

	void deleteByPersonIdAndFieldDefinitionId(UUID personId, UUID fieldDefinitionId);

	boolean existsByFieldDefinitionId(UUID fieldDefinitionId);
}
