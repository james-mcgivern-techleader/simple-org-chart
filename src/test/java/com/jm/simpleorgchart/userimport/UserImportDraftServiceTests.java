package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

class UserImportDraftServiceTests {

	private static final UUID ACTOR = id(1);
	private static final UUID OTHER_ACTOR = id(2);

	private final UserImportWorkflowSession session = new UserImportWorkflowSession();
	private final UserImportDraftService service = new UserImportDraftService(
			session, new UserImportDraftMappingPreviewer());

	@Test
	void headedCreationStoresAParsedDraftWithBlankDefaultsAndNoRawUpload() {
		byte[] upload = csv("Name,Email\nAda,ada@example.com\n");

		UserImportDraftView result = service.create(ACTOR, upload, FirstRow.HEADER, Optional.empty());
		upload[0] = 'X';

		assertThat(result.draft().id().version()).isEqualTo(7);
		assertThat(result.draft().actorId()).isEqualTo(ACTOR);
		assertThat(result.draft().version()).isZero();
		assertThat(result.draft().source().firstRow()).isEqualTo(FirstRow.HEADER);
		assertThat(result.draft().source().headers()).containsExactly("Name", "Email");
		assertThat(result.draft().source().rows()).singleElement().satisfies(row -> {
			assertThat(row.recordNumber()).isEqualTo(2);
			assertThat(row.values()).containsExactly("Ada", "ada@example.com");
		});
		assertThat(result.draft().settings()).isEqualTo(UserImportDraftSettings.blank());
		assertThat(result.clearedMappings()).isEmpty();
		assertThat(session.current(ACTOR)).containsSame(result.draft());
		assertStoredDraftContainsNoRawUploadTypes();
	}

	@Test
	void headerlessCreationTreatsTheFirstRecordAsData() {
		UserImportDraftView result = service.create(
				ACTOR, csv("Ada,ada@example.com\n"), FirstRow.DATA, Optional.empty());

		assertThat(result.draft().source().firstRow()).isEqualTo(FirstRow.DATA);
		assertThat(result.draft().source().headers()).isEmpty();
		assertThat(result.draft().source().rows()).singleElement().satisfies(row -> {
			assertThat(row.recordNumber()).isEqualTo(1);
			assertThat(row.values()).containsExactly("Ada", "ada@example.com");
		});
	}

	@Test
	void successfulCreationReplacesThePriorWorkflowAndMakesItsIdNonCurrent() {
		UserImportDraftView first = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());

		UserImportDraftView replacement = service.create(
				ACTOR, csv("Name\nGrace\n"), FirstRow.HEADER, Optional.empty());

		assertThat(replacement.draft().id()).isNotEqualTo(first.draft().id());
		assertThat(session.current(ACTOR)).containsSame(replacement.draft());
		assertThatThrownBy(() -> service.get(ACTOR, first.draft().id()))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
	}

	@Test
	void parseRejectionCarriesSanitizedImmutableIssuesAndPreservesTheExactPriorWorkflow() {
		UserImportDraftView existing = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());

		assertThatThrownBy(() -> service.create(
				ACTOR, new byte[] {(byte) 0xff}, FirstRow.HEADER, Optional.of(existing.draft().id())))
				.isInstanceOfSatisfying(UserImportDraftService.InvalidDraftException.class, exception -> {
					assertThat(exception).hasMessage("User import draft is invalid");
					assertThat(exception.issues()).singleElement().satisfies(issue -> {
						assertThat(issue.code()).isEqualTo(UserImportIssueCode.INVALID_UTF8);
						assertThat(issue.message()).isEqualTo("CSV file must be UTF-8");
					});
					assertThatThrownBy(() -> exception.issues().clear())
							.isInstanceOf(UnsupportedOperationException.class);
				});
		assertThat(session.current(ACTOR)).containsSame(existing.draft());
	}

	@Test
	void parseRejectionPreservesEveryFieldOfTheExactCurrentConfirmedPreview() {
		ParsedImportSource source = parsedSource(
				"Name,Email,Job,Admin\nAda,ada@example.com,Engineer,true\n");
		UserImportPreviewSettings settings = new UserImportPreviewSettings(
				FirstRow.HEADER,
				new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, "Admin", null),
				ExistingEmailStrategy.REPLACE);
		UserImportIssue issue = new UserImportIssue(
				UserImportIssueCode.ADMINISTRATOR_REQUIRED,
				UserImportIssuePhase.PROPOSED_STATE,
				null,
				null,
				null,
				UserImportIssueCode.ADMINISTRATOR_REQUIRED.message());
		StoredUserImportPreview preview = new StoredUserImportPreview(
				id(21),
				ACTOR,
				settings,
				source,
				17L,
				List.of(),
				List.of(issue),
				List.of(),
				List.of(),
				0,
				Optional.empty(),
				true);
		session.replace(preview);

		assertThatThrownBy(() -> service.create(
				ACTOR, new byte[] {(byte) 0xff}, FirstRow.HEADER, Optional.of(preview.id())))
				.isInstanceOf(UserImportDraftService.InvalidDraftException.class);

		StoredUserImportPreview current = (StoredUserImportPreview) session.current(ACTOR).orElseThrow();
		assertThat(current).isSameAs(preview);
		assertThat(current.id()).isEqualTo(id(21));
		assertThat(current.actorId()).isEqualTo(ACTOR);
		assertThat(current.settings()).isSameAs(settings);
		assertThat(current.source()).isSameAs(source);
		assertThat(current.capturedOrganisationRevision()).isEqualTo(17L);
		assertThat(current.rows()).isEmpty();
		assertThat(current.issues()).containsExactly(issue);
		assertThat(current.newTeams()).isEmpty();
		assertThat(current.newJobRoles()).isEmpty();
		assertThat(current.proposal()).isEmpty();
		assertThat(current.confirmed()).isTrue();
	}

	@Test
	void responsePreviewFailurePreservesTheExactPriorWorkflow() {
		UserImportDraftView existing = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());
		RuntimeException failure = new RuntimeException("preview failed");
		UserImportDraftService failingService = new UserImportDraftService(
				session,
				new UserImportDraftMappingPreviewer() {
					@Override
					public UserImportDraftMappingPreview preview(
							ParsedImportSource source,
							UserImportDraftSettings settings) {
						throw failure;
					}
				});

		assertThatThrownBy(() -> failingService.create(
				ACTOR, csv("Name\nGrace\n"), FirstRow.HEADER, Optional.empty()))
				.isSameAs(failure);
		assertThat(session.current(ACTOR)).containsSame(existing.draft());
	}

	@Test
	void correctedUploadInheritsOnlyCompatibleMappingsAndTheConflictPolicyFromCurrentDraft() {
		UserImportDraftView initial = service.create(ACTOR, csv(
				"Name,Email,Job,Manager,Team,Supplier,Admin\n"
						+ "Ada,ada@example.com,Engineer,boss@example.com,Platform,Acme,true\n"),
				FirstRow.HEADER, Optional.empty());
		UserImportDraftSettings inherited = new UserImportDraftSettings(
				new UserImportMappings(
						"{Name}",
						"person+{Email}",
						"#{3}",
						"{Manager}",
						"Platform",
						"#{6}",
						"Admin",
						null),
				ExistingEmailStrategy.SKIP);
		UserImportDraftView saved = service.updateSettings(
				ACTOR,
				initial.draft().id(),
				new UserImportDraftEtag(initial.draft().id(), initial.draft().version()),
				inherited);

		UserImportDraftView replacement = service.create(ACTOR, csv(
				"Name,Email,Department,Admin\n"
						+ "Ada,ada@example.com,Engineering,true\n"),
				FirstRow.HEADER, Optional.of(saved.draft().id()));

		assertThat(replacement.draft().settings().mappings()).isEqualTo(new UserImportMappings(
				"{Name}", "person+{Email}", "#{3}", null, "Platform", null, "Admin", null));
		assertThat(replacement.draft().settings().existingEmailStrategy()).isEqualTo(ExistingEmailStrategy.SKIP);
		assertThat(replacement.clearedMappings())
				.containsExactlyInAnyOrder(UserImportField.MANAGER_EMAIL, UserImportField.SUPPLIER_NAME);
		assertThat(service.get(ACTOR, replacement.draft().id()).clearedMappings()).isEmpty();
	}

	@Test
	void correctedUploadPreservesFixedAdministratorValuesAndPositionalFallbackTokens() {
		UserImportDraftView initial = service.create(ACTOR, csv(
				"{Name},Email\nAda,ada@example.com\n"), FirstRow.HEADER, Optional.empty());
		UserImportDraftSettings inherited = new UserImportDraftSettings(
				new UserImportMappings("#{1}", "{Email}", "Engineer", null, null, null, null, true),
				ExistingEmailStrategy.REPLACE);
		UserImportDraftView saved = service.updateSettings(
				ACTOR,
				initial.draft().id(),
				new UserImportDraftEtag(initial.draft().id(), 0),
				inherited);

		UserImportDraftView replacement = service.create(ACTOR, csv(
				"Different,Email\nGrace,grace@example.com\n"),
				FirstRow.HEADER, Optional.of(saved.draft().id()));

		assertThat(replacement.draft().settings()).isEqualTo(inherited);
		assertThat(replacement.clearedMappings()).isEmpty();
	}

	@Test
	void correctedUploadCanInheritCurrentPreviewSettings() {
		ParsedImportSource source = parsedSource("Name,Email,Job,Admin\nAda,ada@example.com,Engineer,true\n");
		UserImportPreviewSettings previewSettings = new UserImportPreviewSettings(
				FirstRow.HEADER,
				new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, "Admin", null),
				ExistingEmailStrategy.REPLACE);
		StoredUserImportPreview preview = new StoredUserImportPreview(
				id(20), ACTOR, previewSettings, source, 7L,
				List.of(), List.of(), List.of(), List.of(),
				0, Optional.empty());
		session.replace(preview);

		UserImportDraftView replacement = service.create(ACTOR, csv(
				"Name,Email,Job,Admin\nGrace,grace@example.com,Scientist,false\n"),
				FirstRow.HEADER, Optional.of(preview.id()));

		assertThat(replacement.draft().settings()).isEqualTo(new UserImportDraftSettings(
				previewSettings.mappings(), ExistingEmailStrategy.REPLACE));
		assertThat(session.current(ACTOR)).containsSame(replacement.draft());
	}

	@Test
	void inheritanceRejectsForeignOrNonCurrentIdsWithoutDisclosingOrReplacingTheWorkflow() {
		UserImportDraftView current = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());

		assertThatThrownBy(() -> service.create(
				OTHER_ACTOR, csv("Name\nGrace\n"), FirstRow.HEADER, Optional.of(current.draft().id())))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
		assertThatThrownBy(() -> service.create(
				ACTOR, csv("Name\nGrace\n"), FirstRow.HEADER, Optional.of(id(999))))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
		assertThat(session.current(ACTOR)).containsSame(current.draft());
	}

	@Test
	void settingsUpdateKeepsTheSourceAndIdIncrementsTheVersionAndRebuildsSamples() {
		UserImportDraftView initial = service.create(ACTOR, csv(
				"Name,Email,Job\nAda,ada@example.com,Engineer\n"),
				FirstRow.HEADER, Optional.empty());
		UserImportDraftSettings settings = new UserImportDraftSettings(
				new UserImportMappings("Person: {Name}", "{Email}", "{Job}", null, null, null, null, false),
				ExistingEmailStrategy.ERROR);

		UserImportDraftView updated = service.updateSettings(
				ACTOR,
				initial.draft().id(),
				new UserImportDraftEtag(initial.draft().id(), 0),
				settings);

		assertThat(updated.draft().id()).isEqualTo(initial.draft().id());
		assertThat(updated.draft().source()).isSameAs(initial.draft().source());
		assertThat(updated.draft().settings()).isEqualTo(settings);
		assertThat(updated.draft().version()).isEqualTo(1);
		assertThat(updated.mappingPreview().samples().get(UserImportField.FULL_NAME))
				.containsExactly("Person: Ada");
		assertThat(updated.clearedMappings()).isEmpty();
		assertThat(session.current(ACTOR)).containsSame(updated.draft());
	}

	@Test
	void staleSameIdEtagAndMismatchedEtagIdCannotOverwriteNewerSettings() {
		UserImportDraftView initial = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());
		UserImportDraftSettings firstSettings = new UserImportDraftSettings(
				new UserImportMappings("Ada", null, null, null, null, null, null, false),
				ExistingEmailStrategy.ERROR);
		UserImportDraftView updated = service.updateSettings(
				ACTOR, initial.draft().id(), new UserImportDraftEtag(initial.draft().id(), 0), firstSettings);
		UserImportDraftSettings staleSettings = UserImportDraftSettings.blank();

		assertThatThrownBy(() -> service.updateSettings(
				ACTOR, initial.draft().id(), new UserImportDraftEtag(initial.draft().id(), 0), staleSettings))
				.isInstanceOfSatisfying(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(
								com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PRECONDITION_FAILED));
		assertThatThrownBy(() -> service.updateSettings(
				ACTOR, initial.draft().id(), new UserImportDraftEtag(id(999), 1), staleSettings))
				.isInstanceOfSatisfying(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(
								com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PRECONDITION_FAILED));
		assertThat(session.current(ACTOR)).containsSame(updated.draft());
	}

	@Test
	void futureVersionEtagLoadedAgainstOlderSnapshotCannotOverwriteConcurrentUpdateOrReuseItsVersion()
			throws Exception {
		UserImportDraftView initial = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());
		UserImportDraftSettings futureSettings = new UserImportDraftSettings(
				new UserImportMappings("Future", null, null, null, null, null, null, false),
				ExistingEmailStrategy.ERROR);
		UserImportDraftSettings concurrentSettings = new UserImportDraftSettings(
				new UserImportMappings("Concurrent", null, null, null, null, null, null, false),
				ExistingEmailStrategy.SKIP);
		CompletableFuture<Void> previewEntered = new CompletableFuture<>();
		CompletableFuture<Void> releasePreview = new CompletableFuture<>();
		UserImportDraftService delayedService = new UserImportDraftService(
				session,
				new UserImportDraftMappingPreviewer() {
					@Override
					public UserImportDraftMappingPreview preview(
							ParsedImportSource source,
							UserImportDraftSettings settings) {
						previewEntered.complete(null);
						releasePreview.orTimeout(5, TimeUnit.SECONDS).join();
						return super.preview(source, settings);
					}
				});

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			CompletableFuture<Throwable> attemptedFutureUpdate = CompletableFuture.supplyAsync(() -> {
				try {
					delayedService.updateSettings(
							ACTOR,
							initial.draft().id(),
							new UserImportDraftEtag(initial.draft().id(), 1),
							futureSettings);
					return null;
				} catch (Throwable exception) {
					return exception;
				}
			}, executor);
			CompletableFuture.anyOf(previewEntered, attemptedFutureUpdate).get(5, TimeUnit.SECONDS);

			UserImportDraftView concurrent = service.updateSettings(
					ACTOR,
					initial.draft().id(),
					new UserImportDraftEtag(initial.draft().id(), 0),
					concurrentSettings);
			releasePreview.complete(null);

			assertThat(attemptedFutureUpdate.get(5, TimeUnit.SECONDS))
					.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(session.current(ACTOR)).containsSame(concurrent.draft());
			assertThat(concurrent.draft().version()).isEqualTo(1);
			assertThat(concurrent.draft().settings()).isEqualTo(concurrentSettings);
		}
	}

	@Test
	void settingsUpdateRejectsUnboundedValuesAndPreservesTheExactDraft() {
		UserImportDraftView current = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());
		UserImportDraftSettings unbounded = new UserImportDraftSettings(
				new UserImportMappings("x".repeat(1_001), null, null, null, null, null, null, null),
				ExistingEmailStrategy.ERROR);

		assertThatThrownBy(() -> service.updateSettings(
				ACTOR,
				current.draft().id(),
				new UserImportDraftEtag(current.draft().id(), current.draft().version()),
				unbounded))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Import mapping values must not exceed 1,000 characters");
		assertThat(session.current(ACTOR)).containsSame(current.draft());
	}

	@Test
	void getAndUpdateUseTheSameNonDisclosingNotFoundResultForActorMismatch() {
		UserImportDraftView current = service.create(
				ACTOR, csv("Name\nAda\n"), FirstRow.HEADER, Optional.empty());

		assertThatThrownBy(() -> service.get(OTHER_ACTOR, current.draft().id()))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
		assertThatThrownBy(() -> service.updateSettings(
				OTHER_ACTOR,
				current.draft().id(),
				new UserImportDraftEtag(current.draft().id(), current.draft().version()),
				UserImportDraftSettings.blank()))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
		assertThat(session.current(ACTOR)).containsSame(current.draft());
	}

	@Test
	void settingsRequestCreatesTheImmutableDomainValueAndRejectsMissingMembers() {
		UserImportMappings mappings = new UserImportMappings(
				"{Name}", "{Email}", "{Job}", null, null, null, null, false);
		UserImportDraftSettingsRequest request = new UserImportDraftSettingsRequest(
				mappings, ExistingEmailStrategy.SKIP);

		assertThat(request.toSettings()).isEqualTo(
				new UserImportDraftSettings(mappings, ExistingEmailStrategy.SKIP));
		assertThatThrownBy(() -> new UserImportDraftSettingsRequest(null, ExistingEmailStrategy.ERROR))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Import mappings are required");
		assertThatThrownBy(() -> new UserImportDraftSettingsRequest(mappings, null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Existing email strategy is required");
	}

	private static ParsedImportSource parsedSource(String csv) {
		CsvParsingResult result = new CsvImportParser().parse(csv(csv), FirstRow.HEADER);
		return ((CsvParsingResult.Parsed) result).source();
	}

	private static byte[] csv(String value) {
		return value.getBytes(StandardCharsets.UTF_8);
	}

	private static void assertStoredDraftContainsNoRawUploadTypes() {
		List<Class<?>> forbiddenTypes = List.of(
				byte[].class, MultipartFile.class, HttpServletRequest.class, HttpSession.class);

		assertThat(StoredUserImportDraft.class.getRecordComponents())
				.extracting(RecordComponent::getType)
				.allSatisfy(componentType ->
						assertThat(forbiddenTypes).noneMatch(type -> type.isAssignableFrom(componentType)));
		assertThat(StoredUserImportDraft.class.getDeclaredFields())
				.extracting(java.lang.reflect.Field::getType)
				.allSatisfy(fieldType ->
						assertThat(forbiddenTypes).noneMatch(type -> type.isAssignableFrom(fieldType)));
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}
}
