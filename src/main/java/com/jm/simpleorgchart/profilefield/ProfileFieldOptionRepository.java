package com.jm.simpleorgchart.profilefield;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProfileFieldOptionRepository extends JpaRepository<ProfileFieldOption, UUID> {
	List<ProfileFieldOption> findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(UUID definitionId);
	boolean existsByIdAndDefinition_Id(UUID id, UUID definitionId);
}
