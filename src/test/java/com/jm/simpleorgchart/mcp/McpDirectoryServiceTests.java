package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.jm.simpleorgchart.orgimport.OrganisationDataSnapshotReader;
import com.jm.simpleorgchart.setup.ApplicationSetupService;

class McpDirectoryServiceTests {

	private static final UUID PERSON_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID TEAM_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final McpPersonView PERSON = person(PERSON_ID, null);
	private static final McpTeamView TEAM = new McpTeamView(TEAM_ID, "Équipe Platform", "#123456");
	private static final McpCursor.OrderingKey DATABASE_KEY = new McpCursor.OrderingKey("database-folded", "person@example.com", PERSON_ID);
	private static final McpCursor.OrderingKey SENTINEL_KEY = new McpCursor.OrderingKey("sentinel", "sentinel@example.com", new UUID(0, 3));
	private final ApplicationSetupService setup = mock(ApplicationSetupService.class);
	private final OrganisationDataSnapshotReader revisions = mock(OrganisationDataSnapshotReader.class);
	private final McpDirectoryRepository repository = mock(McpDirectoryRepository.class);
	private final McpCursorCodec codec = new McpCursorCodec(Base64.getUrlEncoder().withoutPadding()
			.encodeToString(new byte[32]), Duration.ofMinutes(15), Clock.systemUTC(), new SecureRandom());
	private final McpDirectoryService service = new McpDirectoryService(setup, revisions, repository, codec);

	@BeforeEach
	void completeInstallation() {
		when(setup.isComplete()).thenReturn(true);
		when(revisions.currentRevision()).thenReturn(7L);
	}

	@Test
	void allTenMethodsRejectIncompleteSetupBeforeMalformedArgumentsOrAnyDirectoryRead() {
		when(setup.isComplete()).thenReturn(false);
		List<Executable> calls = List.of(
				() -> service.searchPeopleByName(null, 0, "invalid"),
				() -> service.searchPeopleByEmail(null, 0, "invalid"),
				() -> service.searchPeopleByTeam(null, 0, "invalid"),
				() -> service.getPersonByEmail(null), () -> service.getPersonById(null),
				() -> service.listDirectReports(null, null, 0, "invalid"),
				() -> service.getReportingChain(null, null),
				() -> service.listTeamMembers(null, null, 0, "invalid"),
				() -> service.getTeamSize(null, null), () -> service.listAllJobRoles(0, "invalid"));
		calls.forEach(call -> fails(McpErrorCode.INSTALLATION_NOT_READY, call));
		verifyNoInteractions(repository, revisions);
	}

	@ParameterizedTest
	@MethodSource("invalidSearches")
	void allSearchesRejectMissingShortLongBlankOrLeadingWhitespace(String query) {
		for (String method : List.of("name", "email", "team")) stubSearch(method, "abc", empty());
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.searchPeopleByName(query, null, null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.searchPeopleByEmail(query, null, null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.searchPeopleByTeam(query, null, null));
		verifyNoInteractions(repository, revisions);
	}

	static Stream<String> invalidSearches() {
		return Stream.of(null, "", "ab", "   ", " abc", "\tabc", "\u2003abc", "\u0085abc", "a  ", "a".repeat(201));
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team" })
	void searchNormalizesWhitespaceEscapesLikeCharactersAndPreservesUnicodeCase(String method) {
		String escaped = "ΟΣ İPEK !! !% !_";
		stubSearch(method, escaped, new McpRepositorySlice<>(List.of(PERSON), List.of(DATABASE_KEY)));
		assertThat(search(method, "ΟΣ\t  İPEK ! % _  ", null, null).items()).containsExactly(PERSON);
		// Three and 200 characters are inclusive; the default requests 25 plus the sentinel.
		stubSearch(method, "abc", empty());
		assertThat(search(method, "abc", null, null).items()).isEmpty();
		stubSearch(method, "a".repeat(200), empty());
		assertThat(search(method, "a".repeat(200), 100, null).items()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(ints = { -1, 0, 101, Integer.MAX_VALUE })
	void everyPagedMethodRejectsInvalidLimits(int limit) {
		knownReferences();
		for (String method : pageMethods()) fails(McpErrorCode.INVALID_ARGUMENT, () -> page(method, limit, null));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "bad", "1-1-1-1-1", " 00000000-0000-0000-0000-000000000001" })
	void malformedUuidIsInvalidForAllExactIdReferences(String id) {
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getPersonById(id));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.listDirectReports(id, null, null, null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getReportingChain(id, null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.listTeamMembers(id, null, null, null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getTeamSize(id, null));
	}

	@Test
	void alternativesRequireExactlyOneSuppliedValueIncludingBlankValues() {
		for (String id : new String[] { null, PERSON_ID.toString(), "" }) {
			String alternative = id == null ? null : "person@example.com";
			fails(McpErrorCode.INVALID_ARGUMENT, () -> service.listDirectReports(id, alternative, null, null));
			fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getReportingChain(id, alternative));
			fails(McpErrorCode.INVALID_ARGUMENT, () -> service.listTeamMembers(id, alternative, null, null));
			fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getTeamSize(id, alternative));
		}
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getPersonById(null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getTeamSize(null, " \t "));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "missing-at", "person@localhost", "person @example.com" })
	void exactEmailUsesApplicationValidation(String email) {
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getPersonByEmail(email));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.listDirectReports(null, email, null, null));
		fails(McpErrorCode.INVALID_ARGUMENT, () -> service.getReportingChain(null, email));
	}

	@Test
	void exactEmailAndTeamNameNormalizeWithoutLosingIncompletePeople() {
		when(repository.findPersonByEmail("person@example.com")).thenReturn(Optional.of(PERSON));
		when(repository.findTeamByName("ÉQUIPE Platform")).thenReturn(Optional.of(TEAM));
		when(repository.countTeamMembers(TEAM_ID)).thenReturn(3L);
		assertThat(service.getPersonByEmail("  PERSON@EXAMPLE.COM  ")).isEqualTo(PERSON);
		assertThat(service.getTeamSize(null, "  ÉQUIPE\t  Platform \n")).isEqualTo(new McpTeamSizeView(TEAM, 3));
	}

	@Test
	void unknownExactReferencesReturnTheirNotFoundCodeEvenWithACursor() {
		fails(McpErrorCode.PERSON_NOT_FOUND, () -> service.getPersonById(PERSON_ID.toString()));
		fails(McpErrorCode.PERSON_NOT_FOUND, () -> service.getPersonByEmail("person@example.com"));
		fails(McpErrorCode.PERSON_NOT_FOUND, () -> service.listDirectReports(PERSON_ID.toString(), null, 1, "bad"));
		fails(McpErrorCode.PERSON_NOT_FOUND, () -> service.getReportingChain(null, "person@example.com"));
		fails(McpErrorCode.TEAM_NOT_FOUND, () -> service.listTeamMembers(TEAM_ID.toString(), null, 1, "bad"));
		fails(McpErrorCode.TEAM_NOT_FOUND, () -> service.getTeamSize(null, "Missing"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members", "roles" })
	void allPagesUseDatabaseKeysStripSentinelAndBindToolLimitAndSubject(String method) {
		knownReferences();
		stubPage(method, true);
		McpPage<?> first = page(method, 1, null);
		assertThat(first.items()).hasSize(1);
		assertThat(first.hasMore()).isTrue();
		assertThat(first.nextCursor()).isNotBlank();
		McpCursor cursor = codec.decode(first.nextCursor(), tool(method), fingerprint(subject(method)), 1, 7);
		assertThat(cursor.orderingKey()).isEqualTo(DATABASE_KEY);
		assertThat(page(method, 1, first.nextCursor()).items()).hasSize(1);
		verifyPageCall(method, DATABASE_KEY, 2);
		fails(McpErrorCode.INVALID_CURSOR, () -> page(method, 2, first.nextCursor()));
		fails(McpErrorCode.INVALID_CURSOR, () -> page(method, 1, ""));
		when(revisions.currentRevision()).thenReturn(8L);
		fails(McpErrorCode.STALE_CURSOR, () -> page(method, 1, first.nextCursor()));
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members", "roles" })
	void allPagesReadRevisionBeforeQueryAndAfterItAndRejectInitialPageRaces(String method) {
		knownReferences();
		stubPage(method, false);
		when(revisions.currentRevision()).thenReturn(7L, 8L);
		fails(McpErrorCode.STALE_CURSOR, () -> page(method, 1, null));
		var order = inOrder(revisions, repository);
		order.verify(revisions).currentRevision();
		if (method.equals("reports")) order.verify(repository).findPersonById(PERSON_ID);
		if (method.equals("members")) order.verify(repository).findTeamById(TEAM_ID);
		verifyOrderedPageCall(order, method);
		order.verify(revisions).currentRevision();
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members", "roles" })
	void allContinuationPagesDiscardRowsWhenRevisionChangesAfterCursorVerification(String method) {
		knownReferences();
		stubPage(method, true);
		String cursor = page(method, 1, null).nextCursor();
		when(revisions.currentRevision()).thenReturn(7L, 8L);
		fails(McpErrorCode.STALE_CURSOR, () -> page(method, 1, cursor));
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members", "roles" })
	void allPagesReadRevisionBeforeRejectingInvalidCursorAndDoNotQuery(String method) {
		knownReferences();
		fails(McpErrorCode.INVALID_CURSOR, () -> page(method, 1, "bad"));
		verify(revisions).currentRevision();
		if (method.equals("reports")) verify(repository).findPersonById(PERSON_ID);
		else if (method.equals("members")) verify(repository).findTeamById(TEAM_ID);
		org.mockito.Mockito.verifyNoMoreInteractions(repository);
	}

	@Test
	void exactSubjectsBindResolvedIdsAcrossAlternativeSpellings() {
		knownReferences();
		when(repository.findPersonByEmail("person@example.com")).thenReturn(Optional.of(PERSON));
		when(repository.findTeamByName("éQUIPE Platform")).thenReturn(Optional.of(TEAM));
		stubPage("reports", true);
		stubPage("members", true);
		String reports = page("reports", 1, null).nextCursor();
		assertThat(service.listDirectReports(null, " PERSON@Example.com ", 1, reports).items()).hasSize(1);
		String members = page("members", 1, null).nextCursor();
		assertThat(service.listTeamMembers(null, " éQUIPE  Platform ", 1, members).items()).hasSize(1);
		UUID otherId = UUID.randomUUID();
		when(repository.findPersonById(otherId)).thenReturn(Optional.of(person(otherId, null)));
		fails(McpErrorCode.INVALID_CURSOR, () -> service.listDirectReports(otherId.toString(), null, 1, reports));
		when(repository.findTeamById(otherId)).thenReturn(Optional.of(new McpTeamView(otherId, "Other", "#123456")));
		fails(McpErrorCode.INVALID_CURSOR, () -> service.listTeamMembers(otherId.toString(), null, 1, members));
	}

	@Test
	void normalizedSearchCursorRejectsDifferentQueryAndTool() {
		stubSearch("name", "ΟΣ Platform", new McpRepositorySlice<>(List.of(PERSON, PERSON), List.of(DATABASE_KEY, DATABASE_KEY)));
		String cursor = service.searchPeopleByName("ΟΣ  Platform  ", 1, null).nextCursor();
		assertThat(service.searchPeopleByName("ΟΣ\tPlatform", 1, cursor).items()).hasSize(1);
		fails(McpErrorCode.INVALID_CURSOR, () -> service.searchPeopleByName("ΟΣ Other", 1, cursor));
		fails(McpErrorCode.INVALID_CURSOR, () -> service.searchPeopleByEmail("ΟΣ Platform", 1, cursor));
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members", "roles" })
	void terminalAndEmptyPagesHaveNoContinuation(String method) {
		knownReferences();
		stubPage(method, false);
		McpPage<?> page = page(method, 1, null);
		assertThat(page.items()).isEmpty();
		assertThat(page.hasMore()).isFalse();
		assertThat(page.nextCursor()).isNull();
	}

	@Test
	void chainReturnsRequestedPersonFirstAndRootOnlyForTopLevelPeople() {
		knownReferences();
		when(repository.reportingChain(PERSON_ID, 1_000)).thenReturn(new McpReportingChainRead(List.of(PERSON), false, false, false));
		assertThat(service.getReportingChain(PERSON_ID.toString(), null)).containsExactly(PERSON);
		McpPersonView child = person(PERSON_ID, TEAM_ID);
		McpPersonView root = person(TEAM_ID, null);
		when(repository.reportingChain(PERSON_ID, 1_000)).thenReturn(new McpReportingChainRead(List.of(child, root), false, false, false));
		assertThat(service.getReportingChain(PERSON_ID.toString(), null)).containsExactly(child, root);
	}

	@ParameterizedTest
	@ValueSource(strings = { "cycleFlag", "danglingFlag", "duplicate", "terminal", "wrongRoot", "disconnected", "empty" })
	void chainRejectsCorruptionAtomically(String corruption) {
		knownReferences();
		List<McpPersonView> rows = switch (corruption) {
			case "duplicate" -> List.of(person(PERSON_ID, TEAM_ID), person(TEAM_ID, PERSON_ID), PERSON);
			case "terminal" -> List.of(person(PERSON_ID, TEAM_ID));
			case "wrongRoot" -> List.of(person(TEAM_ID, null));
			case "disconnected" -> List.of(PERSON, person(TEAM_ID, null));
			case "empty" -> List.of();
			default -> List.of(PERSON);
		};
		when(repository.reportingChain(PERSON_ID, 1_000)).thenReturn(new McpReportingChainRead(rows,
				corruption.equals("cycleFlag"), corruption.equals("danglingFlag"), false));
		fails(McpErrorCode.ORGANISATION_STRUCTURE_INVALID, () -> service.getReportingChain(PERSON_ID.toString(), null));
	}

	@Test
	void exactlyOneThousandPeopleEndingAtRootSucceedAndOneMoreFails() {
		knownReferences();
		List<McpPersonView> thousand = chain(1_000);
		when(repository.reportingChain(PERSON_ID, 1_000)).thenReturn(new McpReportingChainRead(thousand, false, false, false));
		assertThat(service.getReportingChain(PERSON_ID.toString(), null)).containsExactlyElementsOf(thousand);
		when(repository.reportingChain(PERSON_ID, 1_000)).thenReturn(new McpReportingChainRead(chain(1_001), false, false, false));
		fails(McpErrorCode.RESULT_LIMIT_EXCEEDED, () -> service.getReportingChain(PERSON_ID.toString(), null));
		when(repository.reportingChain(PERSON_ID, 1_000)).thenReturn(new McpReportingChainRead(thousand, false, false, true));
		fails(McpErrorCode.RESULT_LIMIT_EXCEEDED, () -> service.getReportingChain(PERSON_ID.toString(), null));
	}

	private void knownReferences() {
		when(repository.findPersonById(PERSON_ID)).thenReturn(Optional.of(PERSON));
		when(repository.findTeamById(TEAM_ID)).thenReturn(Optional.of(TEAM));
	}

	private void stubSearch(String method, String query, McpRepositorySlice<McpPersonView> result) {
		switch (method) {
			case "name" -> when(repository.searchPeopleByName(eq(query), any(), anyInt())).thenReturn(result);
			case "email" -> when(repository.searchPeopleByEmail(eq(query), any(), anyInt())).thenReturn(result);
			case "team" -> when(repository.searchPeopleByTeam(eq(query), any(), anyInt())).thenReturn(result);
			default -> throw new AssertionError(method);
		}
	}

	private McpPage<McpPersonView> search(String method, String query, Integer limit, String cursor) {
		return switch (method) {
			case "name" -> service.searchPeopleByName(query, limit, cursor);
			case "email" -> service.searchPeopleByEmail(query, limit, cursor);
			case "team" -> service.searchPeopleByTeam(query, limit, cursor);
			default -> throw new AssertionError(method);
		};
	}

	private McpPage<?> page(String method, Integer limit, String cursor) {
		return switch (method) {
			case "reports" -> service.listDirectReports(PERSON_ID.toString(), null, limit, cursor);
			case "members" -> service.listTeamMembers(TEAM_ID.toString(), null, limit, cursor);
			case "roles" -> service.listAllJobRoles(limit, cursor);
			default -> search(method, "Query", limit, cursor);
		};
	}

	private void stubPage(String method, boolean hasMore) {
		McpRepositorySlice<McpPersonView> people = hasMore
				? new McpRepositorySlice<>(List.of(PERSON, person(SENTINEL_KEY.id(), null)), List.of(DATABASE_KEY, SENTINEL_KEY)) : empty();
		switch (method) {
			case "reports" -> when(repository.listDirectReports(eq(PERSON_ID), any(), anyInt())).thenReturn(people);
			case "members" -> when(repository.listTeamMembers(eq(TEAM_ID), any(), anyInt())).thenReturn(people);
			case "roles" -> {
				McpJobRoleView role = new McpJobRoleView(PERSON_ID, "Unused role");
				when(repository.listJobRoles(any(), anyInt())).thenReturn(hasMore
						? new McpRepositorySlice<>(List.of(role, new McpJobRoleView(SENTINEL_KEY.id(), "Sentinel")), List.of(DATABASE_KEY, SENTINEL_KEY)) : empty());
			}
			default -> stubSearch(method, "Query", people);
		}
	}

	private void verifyPageCall(String method, McpCursor.OrderingKey key, int size) {
		switch (method) {
			case "name" -> verify(repository).searchPeopleByName("Query", key, size);
			case "email" -> verify(repository).searchPeopleByEmail("Query", key, size);
			case "team" -> verify(repository).searchPeopleByTeam("Query", key, size);
			case "reports" -> verify(repository).listDirectReports(PERSON_ID, key, size);
			case "members" -> verify(repository).listTeamMembers(TEAM_ID, key, size);
			case "roles" -> verify(repository).listJobRoles(key, size);
			default -> throw new AssertionError(method);
		}
	}

	private void verifyOrderedPageCall(org.mockito.InOrder order, String method) {
		switch (method) {
			case "name" -> order.verify(repository).searchPeopleByName("Query", null, 2);
			case "email" -> order.verify(repository).searchPeopleByEmail("Query", null, 2);
			case "team" -> order.verify(repository).searchPeopleByTeam("Query", null, 2);
			case "reports" -> order.verify(repository).listDirectReports(PERSON_ID, null, 2);
			case "members" -> order.verify(repository).listTeamMembers(TEAM_ID, null, 2);
			case "roles" -> order.verify(repository).listJobRoles(null, 2);
			default -> throw new AssertionError(method);
		}
	}

	private static List<String> pageMethods() { return List.of("name", "email", "team", "reports", "members", "roles"); }
	private static <T> McpRepositorySlice<T> empty() { return new McpRepositorySlice<>(List.of(), List.of()); }
	private static McpPersonView person(UUID id, UUID managerId) {
		return new McpPersonView(id, "Person", "person@example.com", null, null, null,
				managerId == null ? null : new McpManagerView(managerId, "Manager", "manager@example.com"), 0);
	}
	private static List<McpPersonView> chain(int size) {
		List<McpPersonView> result = new ArrayList<>();
		for (int index = 1; index <= size; index++) result.add(person(new UUID(0, index), index == size ? null : new UUID(0, index + 1)));
		return result;
	}
	private static String tool(String method) {
		return switch (method) {
			case "reports" -> "list_direct_reports";
			case "members" -> "list_team_members";
			case "roles" -> "list_all_job_roles";
			default -> "search_people_by_" + method;
		};
	}
	private static String subject(String method) {
		return switch (method) {
			case "reports" -> PERSON_ID.toString();
			case "members" -> TEAM_ID.toString();
			case "roles" -> "";
			default -> "Query";
		};
	}
	private static String fingerprint(String value) {
		try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
		catch (java.security.NoSuchAlgorithmException exception) { throw new AssertionError(exception); }
	}
	private static void fails(McpErrorCode code, Executable call) {
		assertThatThrownBy(call::execute).isInstanceOfSatisfying(McpToolException.class,
				exception -> assertThat(exception.code()).isEqualTo(code));
	}
}
