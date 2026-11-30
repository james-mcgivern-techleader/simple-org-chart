package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PersonCustomFieldValueRepository extends JpaRepository<PersonCustomFieldValue, UUID> {
	List<PersonCustomFieldValue> findAllByPersonIdOrderByDefinitionId(UUID personId);
	List<PersonCustomFieldValue> findAllByDefinitionId(UUID definitionId);
	boolean existsByDefinitionId(UUID definitionId);
	@Query("""
			select value from PersonCustomFieldValue value
			where value.singleOptionId = :optionId
			or exists (select selection from PersonCustomFieldValueSelection selection where selection.value = value and selection.optionId = :optionId)
			""")
	List<PersonCustomFieldValue> findAllUsingOption(UUID optionId);
}
