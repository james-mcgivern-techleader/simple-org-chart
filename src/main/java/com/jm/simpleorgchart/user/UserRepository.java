package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

	boolean existsByEmail(EmailAddress email);

	Optional<User> findByEmail(EmailAddress email);

	boolean existsByEmailAndIdNot(EmailAddress email, UUID id);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update User u set u.email = :email where u.id = :id")
	int synchronizeEmail(UUID id, EmailAddress email);

	List<User> findAllByOrderByIdAsc();
}
