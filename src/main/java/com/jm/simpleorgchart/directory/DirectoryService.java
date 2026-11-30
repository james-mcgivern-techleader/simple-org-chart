package com.jm.simpleorgchart.directory;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DirectoryService {
	private static final int MAXIMUM_CHAIN_PEOPLE = 1_000;
	private final DirectoryRepository repository;
	public DirectoryService(DirectoryRepository repository) { this.repository = repository; }
	public DirectoryRelationshipPage search(DirectoryPageRequest request) { return repository.search(request); }
	public Optional<DirectoryPersonDetail> get(UUID personId) { return repository.get(personId); }
	public DirectoryRelationshipPage directReports(UUID personId, DirectoryPageRequest request) { return repository.directReports(personId, request); }
	public DirectoryRelationshipPage peers(UUID personId, DirectoryPageRequest request) { return repository.peers(personId, request); }
	public List<DirectoryPersonSummary> managerChain(UUID personId) {
		DirectoryRelationshipPage page = repository.managerChain(personId, MAXIMUM_CHAIN_PEOPLE);
		if (page.total() > MAXIMUM_CHAIN_PEOPLE || page.items().size() != page.total()) return List.of();
		var seen = new HashSet<UUID>();
		for (DirectoryPersonSummary person : page.items()) if (!seen.add(person.personId())) return List.of();
		return page.items();
	}
}
