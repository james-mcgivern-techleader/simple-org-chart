package com.jm.simpleorgchart.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID>, UserPageRepository {

	boolean existsByEmail(EmailAddress email);
	Optional<User> findByEmail(EmailAddress email);
	boolean existsByEmailAndIdNot(EmailAddress email, UUID id);
	boolean existsByPositionId(UUID positionId);
	Optional<User> findByPositionId(UUID positionId);
	List<User> findAllByPositionIdIn(Collection<UUID> positionIds);

	@Query("""
			SELECT COUNT(u) > 0
			FROM User u
			JOIN u.roles role
			WHERE role = com.jm.simpleorgchart.user.UserRole.ADMIN
			  AND u.id <> :excludedId
			""")
	boolean existsAdministratorOtherThan(@Param("excludedId") UUID excludedId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update User u set u.email = :email where u.id = :id")
	int synchronizeEmail(UUID id, EmailAddress email);

	@Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.roles ORDER BY u.id")
	List<User> findAllForImportSnapshot();

	@Query("""
			SELECT u
			FROM User u
			WHERE LOWER(u.fullName) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '!'
			ORDER BY LOWER(u.fullName), LOWER(u.email), u.id
			""")
	List<User> searchByFullName(String escapedQuery);

	@EntityGraph(attributePaths = "roles")
	List<User> findAllByOrderByIdAsc();

	@Deprecated
	default boolean existsByManagerId(UUID managerId) { return false; }
	@Deprecated
	default boolean existsByTeamId(UUID teamId) { return false; }
	@Deprecated
	default List<User> findAllByManagerIdIsNullOrderByIdAsc() { return List.of(); }
	@Deprecated
	default List<User> findAllByManagerIdOrderByIdAsc(UUID managerId) { return List.of(); }
	@Deprecated
	default List<ReportCount> countReportsByManagerIds(Collection<UUID> managerIds) { return List.of(); }

	@Deprecated
	interface ReportCount {
		UUID getManagerId();
		long getReportCount();
	}
}
