package com.jm.simpleorgchart.setup;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ApplicationSetupRepository extends JpaRepository<ApplicationSetup, Integer> {

	@Query("select setup from ApplicationSetup setup where setup.id = 1")
	Optional<ApplicationSetup> findSingleton();

	// Scalar reads observe each statement's committed revision instead of a cached managed setup entity.
	@Query("select setup.organisationRevision from ApplicationSetup setup where setup.id = 1")
	Optional<Long> findCurrentRevision();

	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select setup from ApplicationSetup setup where setup.id = 1")
	Optional<ApplicationSetup> findSingletonForSnapshot();

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select setup from ApplicationSetup setup where setup.id = 1")
	Optional<ApplicationSetup> findSingletonForUpdate();
}
