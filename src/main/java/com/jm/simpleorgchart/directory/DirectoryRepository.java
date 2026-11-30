package com.jm.simpleorgchart.directory;

import java.util.Optional;
import java.util.UUID;

/** Explicit directory projection boundary; it never returns the administrative UserResponse shape. */
public interface DirectoryRepository {
	Optional<DirectoryPersonDetail> get(UUID personId);
	DirectoryRelationshipPage search(DirectoryPageRequest request);
	DirectoryRelationshipPage directReports(UUID personId, DirectoryPageRequest request);
	DirectoryRelationshipPage peers(UUID personId, DirectoryPageRequest request);
	DirectoryRelationshipPage managerChain(UUID personId, int maximumPeople);
}
