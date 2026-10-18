package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

	boolean existsByEmail(EmailAddress email);

	Optional<User> findByEmail(EmailAddress email);

	boolean existsByEmailAndIdNot(EmailAddress email, UUID id);

	List<User> findAllByOrderByIdAsc();
}
