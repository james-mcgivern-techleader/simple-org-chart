package com.jm.simpleorgchart.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserIdentityRepository extends JpaRepository<UserIdentity, UUID> {

	Optional<UserIdentity> findByIssuerAndSubject(String issuer, String subject);

	Optional<UserIdentity> findByUserId(UUID userId);

	boolean existsByUserId(UUID userId);
}
