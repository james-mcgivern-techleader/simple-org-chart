# Task 5 report — Position-backed Org Chart backend

## Status and commit

Task 5 implemented and committed as `4aca71d107a487687a6c01da2215b88981862310` (`feat: build org charts from positions`).
This report is recorded in the following documentation commit. The worktree is the requested
`/Users/jamesmcgivern/.codex/worktrees/vacant-positions/simple-org-chart`.

## Result

- Chart topology comes exclusively from positions, including vacant roots and vacant managers. Occupants are nullable decoration.
- Exact recursive JSON has eight fields: `id`, `managerPositionId`, `occupancy`, `occupant`, `team`, `jobRole`, `reportCount`, `reports`.
  Occupancy is `OCCUPIED` or `VACANT`; occupied summaries have exactly `id`, `fullName`, `email`, nullable `supplierName`, and sorted `roles`.
- Added `/api/org-chart/positions/{positionId}/reports` and `/api/org-chart/focused-position/{positionId}`.
  Removed the legacy `/api/org-chart/managers/{userId}/reports` mapping. Focused-user reads resolve through occupancy.
- Team focus returns the induced position forest, including vacancies and preserving omitted managers' position IDs.
  Full/default/progressive reads retain actual direct-report counts; default embeds one level only. Focused ancestor counts
  include omitted sibling branches, while those siblings are excluded from the focused tree.
- Complete graph validation precedes every read: cycles, dangling managers, duplicate position/user IDs, duplicate occupants,
  dangling occupancy, missing role/team references. Progressive results must agree with the validated parent links.
- Real user deletion is tested to leave identical forest topology, with only that node's occupant/occupancy changing.

## Files

- `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartNode.java`
- `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java`
- `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java`
- `src/main/java/com/jm/simpleorgchart/position/PositionRepository.java`
- `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`
- `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`
- `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java`

The two repository changes support chart reads: a position-parent ID query and a bulk user entity graph that fetches roles.
The additional security-test change is narrowly required by Task 5: the focused-chart auth fixture now assigns a real position
instead of focusing a provisioned, unassigned user, and verifies USER/ADMIN/anonymous/unknown-local-user behavior on both new routes.
No production authorization code changed.

## TDD and verification evidence

### Required focused red

```sh
./mvnw -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests' test -ntp
```

Before production changes: **24 tests, 19 failures, 2 errors, 0 skipped; BUILD FAILURE**.
Evidence: `/tmp/task5-red.log`. Old user traversal returned empty or invalid forests for position fixtures, omitted vacant
positions, accepted disconnected position cycles, returned the old 10-field JSON, and had no position routes. The two service
errors were consequences of the old traversal returning no selected position/subtree, not compilation failures.

### Snapshot and report-parent mutation checks

```sh
./mvnw -Dskip.npm -Dtest='OrgChartServiceTests#rejectsReportLookupThatDisagreesWithValidatedParentLinks,OrgChartApiComponentTests#bulkReadsUseOneSnapshotWhenOccupancyAndRoleChangeConcurrently' test -ntp
```

Temporarily removed report-parent consistency validation and changed isolation to `READ_COMMITTED`:
**2 tests, 2 failures, 0 errors**. The report mismatch no longer threw; a concurrently committed role name leaked into the
chart (`Changed role` instead of snapshot `Engineer`). Evidence: `/tmp/task5-mutation-red.log`.
Both protections were restored before subsequent green runs. The initial snapshot-test hook tried to call a real method
on a repository interface; that test harness error was corrected by intercepting the concrete TeamService instead.

### Exact focused command after implementation

```sh
./mvnw -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests' test -ntp
```

**27 backend tests passed, 0 failures/errors/skips** (12 service, 5 controller, 10 component).
Evidence: `/tmp/task5-final-focused.log`. Maven's later frontend verification ran 966 tests: **954 passed, 12 failed** in the
staged chart page/search tests below, across 103 files (101 passed, 2 failed). Thus the exact lifecycle command exits with
BUILD FAILURE even though its backend tests pass. No frontend files were changed.

### Focused plus Task 1–3 backend regressions

```sh
./mvnw -Dskip.npm -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests,Position*Tests,UserOccupancyComponentTests,UserControllerTests,UserApiComponentTests' test -ntp
```

**69 tests passed, 0 failures/errors/skips; BUILD SUCCESS**: 27 chart tests plus 42 earlier position/user regressions.
Evidence: `/tmp/task5-regression.log`. `skip.npm` skips only the frontend lifecycle already audited above.
A prior cleanup run flagged unnecessary stubs in the duplicate-position test; fixture setup was tightened and strict Mockito
validation retained. The successful command above ran after that correction.

### Full backend audit

```sh
./mvnw test -ntp
```

Initial audit: **1,560 tests, 7 failures, 142 errors**. One new failure was the unassigned focused-user authorization fixture
in `SecurityComponentTests.focusedOrgChartRequiresKnownUserButNotAdmin`; the fixture was corrected and new route auth cases
were added. Evidence: `/tmp/task5-full-audit.log`.

```sh
./mvnw -Dskip.npm test -ntp
```

Final audit: **1,560 tests, 6 failures, 142 errors, 0 skipped; BUILD FAILURE**.
Evidence: `/tmp/task5-full-final.log`. All 27 chart, all 42 earlier position/user regression, and all 22 security component tests
pass in this final audit. The remaining failures are confined to the deferred health, MCP, organisation import/export, and
user-import suites listed individually below. No remaining failing class is newly introduced by Task 5. The changing total
reflects rewritten chart tests; this is not a claim that the full repository is green.

## Self-review

- Four bulk reads load ordered positions, users with their role collection join-fetched, teams, and job roles. All are inside
  one read-only `REPEATABLE_READ` service transaction; progressive reads add one scalar UUID query on `managerPositionId`.
- The PostgreSQL concurrent-update test proves catalogue reads share a snapshot. Query-count integration coverage adds twelve
  occupied positions with twelve distinct job roles and requires an unchanged full-read query count; progressive reads may
  add at most the one direct-report query. No per-node repository calls or lazy role/name lookups occur during tree assembly.
- Complete validation and indexing are linear in graph/catalogue size. Recursion starts only after validation. Ordered bulk
  results preserve deterministic position ordering. Default/progressive payload depth remains bounded as before; full reads
  retain the existing recursive behavior. Graphviz bounds and escaping code are unchanged.
- Chart service/controller/DTO code no longer reads deprecated structural User getters or manager-report repository bridges.
- `OrgChartNode.user()` and its existing user-based constructors remain explicitly deprecated source adapters solely so
  Task 6's image renderer/tests compile until that planned migration. The service always uses the canonical position-ID
  constructor. No Task 6 image rendering or frontend rendering was implemented; vacancy image handling remains Task 6 work.
- Generic error envelopes, auth rules, Jackson escaping, version `0.0.2-SNAPSHOT`, and fresh-database constraints are unchanged.
- `git diff --check` and `git diff --cached --check` passed before the implementation commit.

## Staged frontend failures from the exact focused lifecycle

- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > pushes autocomplete selection into history while preserving other parameters and reloads Back and Forward views`
- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > retries the same selected user after a focused request failure`
- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > retries the same selected user after a focused render failure`
- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > retains a locally selected name after failure and Reset loads a fresh full chart with other parameters intact`
- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > does not restore a previously loaded full chart when Reset interrupts a pending focus`
- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > switches mode during a pending focus, retains its label, and ignores the stale focused completion`
- `app/features/org-chart/org-chart-page.test.tsx > OrgChartPage > restores the radio mode across full, user, and team Back/Forward states`
- `app/features/org-chart/org-chart-search.test.tsx > OrgChartSearch > commits a real selected user exactly once without a Search button`
- `app/features/org-chart/org-chart-search.test.tsx > OrgChartSearch > commits a keyboard-selected user exactly once`
- `app/features/org-chart/org-chart-search.test.tsx > OrgChartSearch > does not commit after editing a selection`
- `app/features/org-chart/org-chart-search.test.tsx > OrgChartSearch > does not commit after clearing a selection`
- `app/features/org-chart/org-chart-search.test.tsx > OrgChartSearch > preserves free text, clears selection, and immediately searches the new domain when mode changes`

## Staged backend failures from the final full audit

### com.jm.simpleorgchart.health.OrganisationHealthServiceTests

Tests: 6; failures: 4; errors: 0.

- `flagsOnlyManagerSpansAboveTenAndOrdersWiderManagersFirst` — failure
- `calculatesAttentionListsWithStableOrderingAndAllRootCandidates` — failure
- `calculatesStructureContractorsAndDeterministicallyOrderedTeamSizes` — failure
- `rejectsMissingManagersAndDisconnectedCycles` — failure

### com.jm.simpleorgchart.mcp.McpDirectoryRepositoryTests

Tests: 27; failures: 1; errors: 22.

- `boundsChainsToOneThousandAndOneRowsAndDistinguishesExactLimit` — error
- `projectsEveryPersonFieldWithOneManagerReferenceAndImmediateReportCount` — error
- `pagesAllJobRolesIncludingUnusedRolesWithExactNameAndUuidContinuation` — error
- `distinguishesDanglingManagerFromACompleteChain` — error
- `listsOnlyImmediateReportsAndCountsAllAssignedTeamMembers` — error
- `installsTheThreeMcpOrderingIndexes` — failure
- `reportingChainStartsAtRequestedPersonAndUsesOneRecursiveQuery` — error
- `findsPeopleAndTeamsByExactNormalizedReferences` — error
- `personContinuationUsesFoldedEmailThenUuidForEqualNames` — error
- `detectsSelfAndLongerCyclesWithoutRepeatingPeople` — error
- `returnsDatabaseFoldedKeysForUnicodePersonAndRoleContinuation(String)[1]` — error
- `returnsDatabaseFoldedKeysForUnicodePersonAndRoleContinuation(String)[2]` — error
- `searchesLiteralControlCharactersInNamesEmailsAndMultipleTeams(String)[1]` — error
- `searchesLiteralControlCharactersInNamesEmailsAndMultipleTeams(String)[2]` — error
- `searchesLiteralControlCharactersInNamesEmailsAndMultipleTeams(String)[3]` — error
- `searchesLiteralControlCharactersInNamesEmailsAndMultipleTeams(String)[4]` — error
- `searchesLiteralControlCharactersInNamesEmailsAndMultipleTeams(String)[5]` — error
- `keysetPagesMoreThanOneHundredPeopleWithoutGapsOrDuplicates(String)[1]` — error
- `keysetPagesMoreThanOneHundredPeopleWithoutGapsOrDuplicates(String)[2]` — error
- `keysetPagesMoreThanOneHundredPeopleWithoutGapsOrDuplicates(String)[3]` — error
- `keysetPagesMoreThanOneHundredPeopleWithoutGapsOrDuplicates(String)[4]` — error
- `keysetPagesMoreThanOneHundredPeopleWithoutGapsOrDuplicates(String)[5]` — error
- `includesIncompleteProfilesAndSerializesMissingFieldsAsExplicitNull` — error

### com.jm.simpleorgchart.mcp.McpDirectoryServiceComponentTests

Tests: 10; failures: 0; errors: 8.

- `ambiguousOrdinaryTeamNamesRequireAnIdWithoutLeakingNames(String)[1]` — error
- `ambiguousOrdinaryTeamNamesRequireAnIdWithoutLeakingNames(String)[2]` — error
- `allTenMethodsUseRealQueriesAndRetainIncompleteProfilesAndUnusedRoles` — error
- `normalizedTeamNamesPreserveUnicodeForPostgresCaseFolding` — error
- `unicodeAndLiteralSearchesContinueUsingDatabaseOrderingKeys` — error
- `ordinaryStoredTeamNamesResolveByReturnedAndNormalizedName(String)[1]` — error
- `ordinaryStoredTeamNamesResolveByReturnedAndNormalizedName(String)[2]` — error
- `ordinaryStoredTeamNamesResolveByReturnedAndNormalizedName(String)[3]` — error

### com.jm.simpleorgchart.mcp.McpReadOnlyBoundaryTests

Tests: 1; failures: 0; errors: 1.

- `entireOrganisationAndRevisionStayByteForByteUnchangedAcrossTheProtocolBoundary` — error

### com.jm.simpleorgchart.mcp.McpScaleComponentTests

Tests: 12; failures: 0; errors: 12.

- `readsExactlyOneThousandChainPeopleInOneDataQuery` — error
- `maximumApplicationFieldsFitWireBudgetsWithoutTruncation(String)[1]` — error
- `maximumApplicationFieldsFitWireBudgetsWithoutTruncation(String)[2]` — error
- `maximumApplicationFieldsFitWireBudgetsWithoutTruncation(String)[3]` — error
- `maximumApplicationFieldsFitWireBudgetsWithoutTruncation(String)[4]` — error
- `walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String)[1]` — error
- `walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String)[2]` — error
- `walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String)[3]` — error
- `walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String)[4]` — error
- `walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String)[5]` — error
- `walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String)[6]` — error
- `recordsActualQueryPlansAndUsesIndexesForSelectiveAndOrderedPaths` — error

### com.jm.simpleorgchart.mcp.McpStreamableHttpEndToEndTests

Tests: 9; failures: 0; errors: 9.

- `ambiguousTeamNamesReturnSafeActionableErrorsOverHttp` — error
- `officialClientNegotiatesStreamableHttpAndReadsAllTenToolsIncludingBothCursorJourneys` — error
- `incompleteInstallationRejectsEveryToolWithoutDisclosingData` — error
- `malformedAuthenticatedEnvelopeNeverLeaksIntoTransportOrRootLogs` — error
- `actualTransportAuditPreservesClientIdentityAndContainsOnlySafeMetadata` — error
- `everyOfficialClientRequestIsAuthenticatedAndEveryWireResponseIsNoStore` — error
- `domainErrorsAndArgumentFailuresRemainStructuredAndDoNotEchoPrivateInput` — error
- `supportedWriteInvalidatesPersonAndRoleCursors` — error
- `rawHttpRejectsMissingMalformedUnknownDisabledAndRemovedCredentialsBeforeDispatch` — error

### com.jm.simpleorgchart.orgimport.OrganisationDataSnapshotReaderTests

Tests: 1; failures: 0; errors: 1.

- `capturesOneRevisionWithEveryPortableOrganisationRecordAndNoIdentityModel` — error

### com.jm.simpleorgchart.orgimport.OrganisationExportApiComponentTests

Tests: 7; failures: 1; errors: 3.

- `exportsOneThousandPerArrayAndRejectsOneThousandAndOneWithCountsOnly(String)[1]` — error
- `exportsOneThousandPerArrayAndRejectsOneThousandAndOneWithCountsOnly(String)[2]` — error
- `exportsOneThousandPerArrayAndRejectsOneThousandAndOneWithCountsOnly(String)[3]` — error
- `exportsStablePrettyPortableJsonWithoutChangingOrExposingAnAttachedIdentity` — failure

### com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationApiComponentTests

Tests: 4; failures: 0; errors: 4.

- `staleAndMissingPreviewsHaveFixedPrivateErrors` — error
- `csrfAndAdministratorBoundariesProtectTheConfirmationRoute` — error
- `receiptFailureRollsBackAndReturnsFixed500WithoutLeakingDatabaseValues` — error
- `confirmationReturnsOnlyContractFieldsAndReplaysWithLostSession` — error

### com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationApplierTests

Tests: 17; failures: 0; errors: 17.

- `replacementFailureAfterManagerAssignmentsRollsBackEveryPhase` — error
- `independentAppliedValidatorChecksEntireCatalogueAndOmittedPeople` — error
- `appliedValidatorRejectsCollateralChangesToOmittedRecords(String, String, String)[1]` — error
- `appliedValidatorRejectsCollateralChangesToOmittedRecords(String, String, String)[2]` — error
- `appliedValidatorRejectsCollateralChangesToOmittedRecords(String, String, String)[3]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[1]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[2]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[3]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[4]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[5]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[6]` — error
- `everyPersistencePhaseFailureRollsBackAllTables(String, String)[7]` — error
- `createsCataloguesBeforePeopleAndAssignsForwardManagersPreservingOmittedRecordsAndIdentity` — error
- `persistedMismatchFromDatabaseTriggerIsDetectedAndRolledBack` — error
- `proposalWithSelfDemotionIsRejectedBeforeAnyCatalogueWrite` — error
- `corruptedProposalCannotChangeActorOrRemoveOmittedRecords` — error
- `staleRevisionWrongEtagAndForgedFingerprintCannotWrite` — error

### com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationConcurrencyTests

Tests: 3; failures: 0; errors: 3.

- `twoIdenticalRequestsCommitOnceAndReplayIdentically` — error
- `twoKeysForSamePreviewCannotApplyTwice` — error
- `writeGuardSerializesConcurrentOrdinaryMutationAndRejectsStalePreview` — error

### com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationRestartTests

Tests: 1; failures: 0; errors: 1.

- `closedApplicationAndFreshSessionReplayOnlyThePersistedResult` — error

### com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationServiceTests

Tests: 4; failures: 0; errors: 4.

- `exportedFixtureUploadedEvaluatedConfirmedAndReplayedAfterSessionClearIsAnExactNoop` — error
- `failuresAndSuccessAuditContainOnlyFixedOutcomesAndCounts` — error
- `identicalReplaySurvivesSessionLossAndPreviewCannotUseSecondKey` — error
- `missingForeignSupersededAndInvalidPreviewsNeverWrite` — error

### com.jm.simpleorgchart.orgimport.OrganisationImportJourneyTests

Tests: 2; failures: 0; errors: 2.

- `administratorRoundTripsExportThenMergesReviewedChangesAndReplaysDurableReceipts` — error
- `omittedNullablePropertiesRemainInvalidThroughReviewAndRegeneration` — error

### com.jm.simpleorgchart.userimport.UserImportConfirmationApiComponentTests

Tests: 11; failures: 0; errors: 11.

- `receiptInsertFailureRollsBackTheWholeEndpointTransactionAndLeavesThePreviewConfirmable` — error
- `sameKeyReplaysAfterThePreviewIsReplacedAndAfterTheSessionIsLost` — error
- `aDifferentKeyCannotReconfirmTheConfirmedCurrentPreview` — error
- `staleInvalidPreviewRegeneratesFromRetainedStateButRemainsUnconfirmable` — error
- `noOpConfirmationPersistsOneReceiptWithoutChangingTheGraphRevisionOrRowVersion` — error
- `confirmationAppliesTheExactGraphOnceAndTransitionsTheConfirmedPreviewEtag` — error
- `firstChangingPreviewInvalidatesASecondPreviewCapturedAtTheSameRevision` — error
- `organisationMutationAfterPreviewReturns412WithoutImportWritesOrReceipt` — error
- `noOpSuccessLeavesADistinctSameRevisionPreviewConfirmable` — error
- `staleValidPreviewRegeneratesFromRetainedStateAndTheReplacementCanBeConfirmed` — error
- `currentDraftAndReplacedPreviewIdsBothLookMissingAtConfirmation` — error

### com.jm.simpleorgchart.userimport.UserImportConfirmationApplierTests

Tests: 13; failures: 0; errors: 13.

- `sameActorKeyAndFingerprintReplaysPersistedResultWithoutMutation` — error
- `finalStateMismatchRollsBackEveryWriteAndLeavesTheExactSnapshotUnchanged` — error
- `staleLockedRevisionFailsBeforeWritesAndLeavesTheExactSnapshotUnchanged` — error
- `optimisticLockFailureRollsBackAndLeavesTheExactSnapshotUnchanged` — error
- `samePreviewUnderAnotherKeyIsAlreadyConfirmedWithoutMutation` — error
- `mismatchedEtagFailsBeforeWritesAndLeavesTheExactSnapshotUnchanged` — error
- `identicalReplacementPersistsANoopReceiptWithoutDirtyingUserOrRevision` — error
- `createsCataloguesAndForwardManagedUsersThenReplacesExistingUsersAtomically` — error
- `brokenProposalFailsBeforeWritesAndLeavesTheExactSnapshotUnchanged` — error
- `receiptInsertionFailureRollsBackAndLeavesTheExactSnapshotUnchanged` — error
- `sameActorKeyWithDifferentFingerprintConflictsWithoutMutation` — error
- `revisionOverflowRollsBackAndLeavesTheExactSnapshotUnchanged` — error
- `namedDatabaseConstraintFailureRollsBackAndLeavesTheExactSnapshotUnchanged` — error

### com.jm.simpleorgchart.userimport.UserImportConfirmationConcurrencyTests

Tests: 5; failures: 0; errors: 5.

- `requestHoldingTheOldPreviewWhileTheWinnerCommitsReplaysTheWinner` — error
- `requestPausedAfterEmptyFastReceiptLookupReplaysTheFinishedWinner` — error
- `sameActorKeyAndFingerprintRaceReturnsTwoEqual200ResponsesFromOneApplication` — error
- `requestPausedAfterEmptyFastReceiptLookupReplaysAfterTheSessionPreviewIsReplaced` — error
- `differentKeySamePreviewRaceReturnsOne200AndOne409FromOneApplication` — error

### com.jm.simpleorgchart.userimport.UserImportConfirmationRestartTests

Tests: 1; failures: 0; errors: 1.

- `replayAfterApplicationRestartUsesThePersistedReceiptWithoutAnyOrganisationWrite` — error

### com.jm.simpleorgchart.userimport.UserImportDraftApiComponentTests

Tests: 23; failures: 0; errors: 23.

- `writesRequireCsrfAndRejectedWritesLeaveDiscoveryUnchanged` — error
- `everyDraftAndDiscoveryEndpointRequiresAnAuthenticatedLocalAdministrator` — error
- `acceptsExactlyFiveMillionBytesAndRejectsOneMoreWithoutReplacingDiscovery` — error
- `anotherSessionOrActorCannotReadUpdateInheritOrDiscoverPrivateSamples` — error
- `correctedDraftUploadPreservesCompatibleMappingsAndReportsClearedMappingsOnlyOnCreation` — error
- `currentDraftGeneratesANewImmutablePreviewAndAbandonsTheDraftId` — error
- `draftPreviewTransitionRejectsUnknownLengthFormParameterCsrfBeforeServiceAndPreservesExactWorkflow` — error
- `previewDraftTransitionRejectsEveryDetectableBodyBeforeServiceAndPreservesExactWorkflow(NonEmptyTransitionBody)[1]` — error
- `previewDraftTransitionRejectsEveryDetectableBodyBeforeServiceAndPreservesExactWorkflow(NonEmptyTransitionBody)[2]` — error
- `correctedUploadCanInheritFromTheCurrentPreviewAndInvalidatesItsId` — error
- `draftPreviewTransitionRejectsEveryDetectableBodyBeforeServiceAndPreservesExactWorkflow(NonEmptyTransitionBody)[1]` — error
- `draftPreviewTransitionRejectsEveryDetectableBodyBeforeServiceAndPreservesExactWorkflow(NonEmptyTransitionBody)[2]` — error
- `acceptsExactlyOneThousandDataRowsAndRejectsTheNextWithoutReplacingDiscovery(String)[1]` — error
- `acceptsExactlyOneThousandDataRowsAndRejectsTheNextWithoutReplacingDiscovery(String)[2]` — error
- `previewDraftTransitionRejectsUnknownLengthFormParameterCsrfBeforeServiceAndPreservesExactWorkflow` — error
- `structuralFailuresExposeOnlySafeStructuredIssuesAndPreserveDiscovery(String, String)[1]` — error
- `structuralFailuresExposeOnlySafeStructuredIssuesAndPreserveDiscovery(String, String)[2]` — error
- `structuralFailuresExposeOnlySafeStructuredIssuesAndPreserveDiscovery(String, String)[3]` — error
- `structuralFailuresExposeOnlySafeStructuredIssuesAndPreserveDiscovery(String, String)[4]` — error
- `structuralFailuresExposeOnlySafeStructuredIssuesAndPreserveDiscovery(String, String)[5]` — error
- `rowAndWholeOrganisationFailuresStillCreateInspectableImmutablePreviews` — error
- `inconsistentColumnsAndInvalidUtf8AreStructuredRejections` — error
- `mappingRejectionReturnsFreshDiagnosticsAndRetainsTheExactDraftVersionAndRepresentation` — error

### com.jm.simpleorgchart.userimport.UserImportSnapshotReaderTests

Tests: 4; failures: 0; errors: 2.

- `projectsEntityStateWithoutRepositoryAccessOrIdentifierAllocation` — error
- `readsEveryImportProjectionWithTheCapturedOrganisationRevision` — error
