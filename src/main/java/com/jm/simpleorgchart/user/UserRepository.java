package com.jm.simpleorgchart.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID>, UserPageRepository {

	boolean existsByEmail(EmailAddress email);

	Optional<User> findByEmail(EmailAddress email);

	boolean existsByEmailAndIdNot(EmailAddress email, UUID id);

	boolean existsByManagerId(UUID managerId);

	boolean existsByTeamId(UUID teamId);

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

	@Query("""
			SELECT u
			FROM User u
			LEFT JOIN FETCH u.jobRole
			ORDER BY u.id
			""")
	List<User> findAllForImportSnapshot();

	@Query("""
			SELECT u
			FROM User u
			LEFT JOIN FETCH u.jobRole
			WHERE LOWER(u.fullName) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '!'
			ORDER BY LOWER(u.fullName), LOWER(u.email), u.id
			""")
	List<User> searchByFullName(String escapedQuery);

	List<User> findAllByOrderByIdAsc();

	List<User> findAllByManagerIdIsNullOrderByIdAsc();

	List<User> findAllByManagerIdOrderByIdAsc(UUID managerId);

	@Query("""
			SELECT u.managerId AS managerId, COUNT(u) AS reportCount
			FROM User u
			WHERE u.managerId IN :managerIds
			GROUP BY u.managerId
			""")
	List<ReportCount> countReportsByManagerIds(Collection<UUID> managerIds);

	interface ReportCount {

		UUID getManagerId();

		long getReportCount();
	}
}
