package com.jm.simpleorgchart.directory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DirectoryServiceTests {
	@Test
	void rejectsAChainThatRepeatsOrContainsAInconsistentManager() {
		UUID person = UUID.randomUUID();
		UUID position = UUID.randomUUID();
		DirectoryPersonSummary summary = new DirectoryPersonSummary(person, position, "Person", "Person", "Role", "Team", null, null);
		DirectoryRepository repository = new DirectoryRepository() {
			@Override public Optional<DirectoryPersonDetail> get(UUID id) { return Optional.of(new DirectoryPersonDetail(summary, List.of(), page(), page(), page())); }
			@Override public DirectoryRelationshipPage search(DirectoryPageRequest request) { return page(); }
			@Override public DirectoryRelationshipPage directReports(UUID id, DirectoryPageRequest request) { return page(); }
			@Override public DirectoryRelationshipPage peers(UUID id, DirectoryPageRequest request) { return page(); }
			@Override public DirectoryRelationshipPage managerChain(UUID id, int maximumPeople) { return new DirectoryRelationshipPage(List.of(summary, summary), 2); }
		};

		assertThat(new DirectoryService(repository).managerChain(person)).isEmpty();
	}

	private static DirectoryRelationshipPage page() { return new DirectoryRelationshipPage(List.of(), 0); }

	@Test
	void serializesEachDirectoryFieldAsAnExplicitClosedVariant() throws Exception {
		String json = JsonMapper.builder().build().writeValueAsString(new DirectoryFieldValue.Text(UUID.randomUUID(), "office", "Office", "London"));
		assertThat(json).contains("\"type\":\"text\"");
	}
}
