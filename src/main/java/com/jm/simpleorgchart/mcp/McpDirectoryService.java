package com.jm.simpleorgchart.mcp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.orgimport.OrganisationDataSnapshotReader;
import com.jm.simpleorgchart.setup.ApplicationSetupService;

@Service
@ConditionalOnProperty(prefix = "app.mcp", name = "enabled", havingValue = "true")
@Transactional(readOnly = true)
public class McpDirectoryService {

	private static final int MAXIMUM_CHAIN_PEOPLE = 1_000;
	private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
	private final ApplicationSetupService setup;
	private final OrganisationDataSnapshotReader revisions;
	private final McpDirectoryRepository repository;
	private final McpCursorCodec cursors;

	public McpDirectoryService(ApplicationSetupService setup, OrganisationDataSnapshotReader revisions,
			McpDirectoryRepository repository, McpCursorCodec cursors) {
		this.setup = setup;
		this.revisions = revisions;
		this.repository = repository;
		this.cursors = cursors;
	}

	public McpPage<McpPersonView> searchPeopleByName(String query, Integer limit, String cursor) {
		requireSetup();
		String normalized = searchQuery(query);
		McpPageRequest request = McpPageRequest.of(limit, cursor);
		return page("search_people_by_name", normalized, request, revisions.currentRevision(),
				(after, size) -> repository.searchPeopleByName(escapeLike(normalized), after, size));
	}

	public McpPage<McpPersonView> searchPeopleByEmail(String query, Integer limit, String cursor) {
		requireSetup();
		String normalized = searchQuery(query);
		McpPageRequest request = McpPageRequest.of(limit, cursor);
		return page("search_people_by_email", normalized, request, revisions.currentRevision(),
				(after, size) -> repository.searchPeopleByEmail(escapeLike(normalized), after, size));
	}

	public McpPage<McpPersonView> searchPeopleByTeam(String query, Integer limit, String cursor) {
		requireSetup();
		String normalized = searchQuery(query);
		McpPageRequest request = McpPageRequest.of(limit, cursor);
		return page("search_people_by_team", normalized, request, revisions.currentRevision(),
				(after, size) -> repository.searchPeopleByTeam(escapeLike(normalized), after, size));
	}

	public McpPersonView getPersonByEmail(String email) {
		requireSetup();
		return resolvePerson(McpPersonReference.of(null, email));
	}

	public McpPersonView getPersonById(String personId) {
		requireSetup();
		return resolvePerson(McpPersonReference.of(personId, null));
	}

	public McpPage<McpPersonView> listDirectReports(String personId, String email, Integer limit, String cursor) {
		requireSetup();
		McpPersonReference reference = McpPersonReference.of(personId, email);
		McpPageRequest request = McpPageRequest.of(limit, cursor);
		long revision = revisions.currentRevision();
		UUID resolvedId = resolvePerson(reference).id();
		return page("list_direct_reports", resolvedId.toString(), request, revision,
				(after, size) -> repository.listDirectReports(resolvedId, after, size));
	}

	public List<McpPersonView> getReportingChain(String personId, String email) {
		requireSetup();
		McpPersonReference reference = McpPersonReference.of(personId, email);
		long revision = revisions.currentRevision();
		UUID resolvedId = resolvePerson(reference).id();
		McpReportingChainRead chain = repository.reportingChain(resolvedId, MAXIMUM_CHAIN_PEOPLE);
		if (revisions.currentRevision() != revision) throw new McpToolException(McpErrorCode.STALE_CURSOR);
		if (chain.cycleDetected() || chain.danglingManager()) throw invalidStructure();
		List<McpPersonView> people = chain.people();
		if (chain.limitExceeded() || people.size() > MAXIMUM_CHAIN_PEOPLE) {
			throw new McpToolException(McpErrorCode.RESULT_LIMIT_EXCEEDED);
		}
		if (people.isEmpty() || !resolvedId.equals(people.getFirst().id())) throw invalidStructure();
		Set<UUID> visited = new HashSet<>();
		for (int index = 0; index < people.size(); index++) {
			McpPersonView person = people.get(index);
			if (person.id() == null || !visited.add(person.id())) throw invalidStructure();
			if (index == people.size() - 1) {
				if (person.manager() != null) throw invalidStructure();
			}
			else if (person.manager() == null || !people.get(index + 1).id().equals(person.manager().id())) {
				throw invalidStructure();
			}
		}
		return people;
	}

	public McpPage<McpPersonView> listTeamMembers(String teamId, String teamName, Integer limit, String cursor) {
		requireSetup();
		McpTeamReference reference = McpTeamReference.of(teamId, teamName);
		McpPageRequest request = McpPageRequest.of(limit, cursor);
		long revision = revisions.currentRevision();
		UUID resolvedId = resolveTeam(reference).id();
		return page("list_team_members", resolvedId.toString(), request, revision,
				(after, size) -> repository.listTeamMembers(resolvedId, after, size));
	}

	public McpTeamSizeView getTeamSize(String teamId, String teamName) {
		requireSetup();
		McpTeamReference reference = McpTeamReference.of(teamId, teamName);
		long revision = revisions.currentRevision();
		McpTeamView team = resolveTeam(reference);
		long size = repository.countTeamMembers(team.id());
		if (revisions.currentRevision() != revision) throw new McpToolException(McpErrorCode.STALE_CURSOR);
		return new McpTeamSizeView(team, size);
	}

	public McpPage<McpJobRoleView> listAllJobRoles(Integer limit, String cursor) {
		requireSetup();
		McpPageRequest request = McpPageRequest.of(limit, cursor);
		return page("list_all_job_roles", "", request, revisions.currentRevision(), repository::listJobRoles);
	}

	private void requireSetup() {
		if (!setup.isComplete()) throw new McpToolException(McpErrorCode.INSTALLATION_NOT_READY);
	}

	private McpPersonView resolvePerson(McpPersonReference reference) {
		return (switch (reference) {
			case McpPersonReference.ById id -> repository.findPersonById(id.id());
			case McpPersonReference.ByEmail email -> repository.findPersonByEmail(email.email());
		}).orElseThrow(() -> new McpToolException(McpErrorCode.PERSON_NOT_FOUND));
	}

	private McpTeamView resolveTeam(McpTeamReference reference) {
		return switch (reference) {
			case McpTeamReference.ById id -> repository.findTeamById(id.id())
					.orElseThrow(() -> new McpToolException(McpErrorCode.TEAM_NOT_FOUND));
			case McpTeamReference.ByName name -> {
				List<McpTeamView> matches = repository.findTeamsByName(name.name());
				if (matches.isEmpty()) throw new McpToolException(McpErrorCode.TEAM_NOT_FOUND);
				if (matches.size() > 1) throw McpToolException.ambiguousTeamName();
				yield matches.getFirst();
			}
		};
	}

	private <T> McpPage<T> page(String tool, String subject, McpPageRequest request, long revision,
			BiFunction<McpCursor.OrderingKey, Integer, McpRepositorySlice<T>> query) {
		String fingerprint = fingerprint(subject);
		McpCursor.OrderingKey after = request.cursor() == null ? null
				: cursors.decode(request.cursor(), tool, fingerprint, request.limit(), revision).orderingKey();
		McpRepositorySlice<T> slice = query.apply(after, request.limit() + 1);
		if (revisions.currentRevision() != revision) throw new McpToolException(McpErrorCode.STALE_CURSOR);
		boolean hasMore = slice.rows().size() > request.limit();
		List<T> items = hasMore ? slice.rows().subList(0, request.limit()) : slice.rows();
		String nextCursor = hasMore ? cursors.encode(new McpCursor(tool, fingerprint, request.limit(), revision,
				slice.orderingKeys().get(request.limit() - 1))) : null;
		return new McpPage<>(items, hasMore, nextCursor);
	}

	private static String searchQuery(String query) {
		if (query == null || query.isEmpty() || WHITESPACE.matcher(query).lookingAt()
				|| query.codePointCount(0, query.length()) > 200) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
		String normalized = WHITESPACE.matcher(query).replaceAll(" ").strip();
		if (normalized.codePointCount(0, normalized.length()) < 3) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
		return normalized;
	}

	private static String escapeLike(String query) {
		return query.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

	private static String fingerprint(String subject) {
		try {
			// Keep Unicode case intact: Java folding may equate queries PostgreSQL treats differently.
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(subject.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable");
		}
	}

	private static McpToolException invalidStructure() {
		return new McpToolException(McpErrorCode.ORGANISATION_STRUCTURE_INVALID);
	}
}
