# Test coverage

This inventory maps 116 backend and 36 frontend test definitions to the [Testing and observability decision](DECISIONS.md#2026-11-29--testing-and-observability). A parameterised test appears once under its source name and may run several cases. Test fixtures and container configurations are excluded.

## Gaps found in the baseline

| Decision area | Baseline evidence and gap | Coverage added or remaining |
| --- | --- | --- |
| Backend unit | Legacy rows exercise London summer time. A year-round one-hour offset could still pass those assertions. | Added a winter timestamp case. |
| Web slice | Search has a web slice. Frame write and import HTTP contracts ran with MariaDB. | Added create and fetch headers, stale edits, strict replacement JSON, and multipart binding. Moved the existing malformed JSON and edit precondition matrices to the MVC slice. |
| Frontend | Search covered populated results and expired cursors. History covered populated pages and pagination. Both lacked explicit transient-error and empty-state coverage. | Added loading, error, retry, and empty-state assertions for search and filtered history. |
| Import recovery | The recovery query and staged-file cleanup were tested independently. | Exercised the startup runner against a real job store and staged files. A Compose backend restart also verified that both interrupted statuses became `FAILED` and the staged file was removed. |
| Search health and recovery | The integration test covered first publication, recovery, and writes during a later outage. | Added HTTP search, liveness, readiness, and search-health assertions during the later outage and verified real query results after catch-up. |
| MariaDB readiness | Stopping MariaDB left liveness up. Readiness returned `503` after Hikari's 30-second connection acquisition timeout. | Verify a readiness `503` within Compose's four-second budget, liveness during the outage, and database-backed requests after recovery. |
| Metrics | The web slice checked one unavailable search counter increment. Outbox gauges had no direct coverage. | Verify the outbox gauges against MariaDB, search timing on success and unavailability, and import counters and timing on initial, repeat, and partial imports. Oldest pending age is the freshness proxy. |
| Logs and correlation | Unexpected API exceptions and invalid CSV issues had sanitisation tests. The app generated individual failure references. nginx logged search terms from request URLs and Referer headers. | Verify matching HTTP IDs and worker MDC, ECS summaries without filenames or CSV values, and committed Frame Change events without field values. The nginx format omits query strings and Referer headers. |
| Compose smoke | The script waited for database readiness, uploaded the supplied CSV via nginx, and read an imported frame. | Added checks for the expected import counts, search visibility, and creating and editing a draft with a matching Frame Change. |

## Live HTTP error audit

Verified on 2026-11-29 through nginx on a disposable Compose stack. Each response used `application/problem+json` with `type`, `title`, `status`, `detail`, `instance`, `code`, and `traceId`. The response's `X-Request-ID` matched `traceId` exactly. The bodies contained no stack traces, SQL, or implementation class names.

| HTTP status | Trigger | Problem code |
| --- | --- | --- |
| 400 | Malformed JSON in frame creation | `MALFORMED_REQUEST` |
| 404 | Read an absent frame | `FRAME_NOT_FOUND` |
| 412 | Edit a frame using the validator from before a committed edit | `FRAME_VERSION_CONFLICT` |
| 428 | Edit a frame with no `If-Match` header | `PRECONDITION_REQUIRED` |
| 413 | Upload a CSV over Spring's 10 MiB file limit | `IMPORT_FILE_TOO_LARGE` |
| 413 | Send a multipart request over nginx's 11 MiB body limit | `REQUEST_TOO_LARGE` |
| 422 | Upload a CSV header missing `frame_id` | `CSV_HEADER_INVALID`, with a `MISSING_HEADER` field error |
| 503 | Search with OpenSearch stopped | `SEARCH_UNAVAILABLE` |
| 500 | Read an existing frame with MariaDB stopped | `INTERNAL_ERROR` |

The nginx rejection originally returned HTML without a request ID. The rerun verified its Problem Detail with a valid supplied ID and with a generated ID when the header was absent or invalid. The response contained the API path and omitted the query string. The MariaDB outage returned the generic `500` after about 30 seconds. A normal frame read succeeded after MariaDB restarted.

## Backend

### ApplicationTests

MariaDB integration · application startup. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/ApplicationTests.java).

- `contextLoads`

### DatabaseReadinessIntegrationTest

MariaDB integration · readiness deadline, liveness, and recovery with a paused database container. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/DatabaseReadinessIntegrationTest.java).

- `readinessFailsWithinTheComposeBudgetAndRecoversWithMariaDb`

### PersistenceSchemaIntegrationTest

MariaDB integration · Flyway schema and Format Definitions. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/PersistenceSchemaIntegrationTest.java).

- `flywayCreatesThePersistenceTables`
- `flywaySeedsTheKnownFormatDefinitions`

### ApiProblemAdviceTest

MariaDB integration · HTTP error contract and log sanitisation. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/ApiProblemAdviceTest.java).

- `keepsUnexpectedFailureDetailsOutOfTheProblemResponseAndLogs`
- `returnsCsvHeaderFailuresAsUnprocessableContent`
- `replacesAnUnsafeRequestIdAndEchoesTheNewIdOnSuccess`

### ChangeDetectorTest

Backend unit · history diffs and equivalent values. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/ChangeDetectorTest.java).

- `recordsPopulatedInitialValuesInFieldOrder`
- `detectsClearsAndOrdersReferenceChangesWhileIgnoringLinks`
- `ignoresDecimalScaleAndReferenceOrder`

### FrameApiIntegrationTest

MariaDB integration · creation, persistence, and HTTP validation. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameApiIntegrationTest.java).

- `createsAndFetchesAnAttributedDraft`
- `roundTripsAPopulatedDraftWithItsDerivedFormat`
- `reportsAFieldErrorForInvalidFrameState`
- `rejectsInvalidAttributionOnCreate`
- `defaultsCreationAttributionToAnonymous`
- `acceptsOneHundredCharacterActorAsSupplied`
- `rejectsMultipleActorHeaders`
- `distinguishesInvalidAndAbsentFrameIds`

### FrameEditApiIntegrationTest

MariaDB integration · edit contract, history, no-ops, and concurrent writers. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameEditApiIntegrationTest.java).

- `replacesEditableStateAndRecordsOnlyChangedFields`
- `keepsVersionAndHistoryWhenOnlyDecimalScaleAndReferenceOrderDiffer`
- `advancesVersionForAnExternalReferenceOnlyEdit`
- `editsLinkedImportedFramesIndependentlyWithStatusAndLinksIntact`
- `aPeerLinkChangeInvalidatesTheOldTag`
- `requiresAReasonWhenEditingAFrameInAStatusThatNeedsOne`
- `rejectsInvalidReplacementsWithoutAFrameChange`
- `rejectsValidEntityTagsThatDoNotStronglyMatch`
- `acceptsOneStrongMatchAcrossMultipleIfMatchValues`
- `rejectsAStaleTagEvenIfTheRequestedStateIsUnchanged`
- `reportsNotFoundForAnAbsentFrame`
- `defaultsReplacementAttributionToAnonymous`
- `competingEditsWithTheSameTagCommitExactlyOneChange`
- `concurrentReferenceAdditionsWithTheSameTagYieldOneConflict`

### FrameEditableStateTest

Backend unit · no-op detection. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameEditableStateTest.java).

- `normalisesDecimalsReferenceOrderAndDerivedFormatWhileComparingStatusAndLinks`

### FrameHistoryApiIntegrationTest

MariaDB integration · history sorting, pagination, and HTTP validation. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameHistoryApiIntegrationTest.java).

- `filtersBeforePagingAndUsesEventIdToBreakTimestampTies`
- `distinguishesAnEmptyFilteredPageFromAnUnknownFrame`
- `rejectsInvalidHistoryQueries`
- `rejectsRepeatedSourceValues`
- `rejectsAMisspelledSourceFilter`
- `serviceReturnsOnlyPageItemsAndTheContinuationCursor`

### FrameHistoryTransactionIntegrationTest

MariaDB integration · atomic history and no-op writes. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameHistoryTransactionIntegrationTest.java).

- `commitsOneEditAndItsMatchingHistoryRow`
- `rollsBackTheEditAndFlushedHistoryOnFailure`
- `executesOnlyReadsForANoOpEdit`

### FrameIdAllocatorIntegrationTest

MariaDB integration · business ID allocation. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameIdAllocatorIntegrationTest.java).

- `allocatesUiFrameIdsFromTheReservedRange`

### FrameImportGroupIntegrationTest

MariaDB integration · atomic linked imports and no-op detection. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameImportGroupIntegrationTest.java).

- `createsAConnectedPairAndTheirHistoryAtomically`
- `updatesCsvManagedStateOnceThenTreatsTheSameStateAsUnchanged`
- `removesALinkAndVersionsBothImportedEndpointsOnce`
- `rollsBackTheWholeGroupWhenHistoryCannotReferenceTheImportJob`

### FrameOptionsApiIntegrationTest

MariaDB integration · stored form options. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameOptionsApiIntegrationTest.java).

- `servesDomainOptionsAndDistinctStoredLocationSuggestions`

### FrameSearchMvcTest

Web slice · search HTTP contract, error sanitisation, and unavailable counter. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameSearchMvcTest.java).

- `returnsSummariesTotalsCursorAndFacetCounts`
- `reportsSearchFailureOnceWithoutExposingTheCause`
- `rejectsInvalidQueryParameters`

### FrameWriteMvcTest

Web slice · create and fetch headers, strict JSON, and edit preconditions. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameWriteMvcTest.java).

- `createsAndFetchesAFrameWithItsLocationAndStrongTag`
- `rejectsMalformedOrCoercedJson`
- `rejectsServerOwnedFieldsInAReplacement`
- `rejectsMissingOrMalformedIfMatch`
- `mapsAStaleEditToPreconditionFailed`

### FrameStoreIntegrationTest

MariaDB integration · frame mappings, constraints, history, and rollback. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameStoreIntegrationTest.java).

- `readsStoredHistoryWithExtraProperties`
- `savesAndReloadsACompleteFrameWithItsCreationHistory`
- `locationOnlyEditAdvancesTheRootVersionAndAppendsHistory`
- `linkedFramesAreStoredOnceAndReadSymmetrically`
- `editsAnExternalReferenceWithoutRecreatingItsIdentity`
- `rejectsAStaleEditWithoutAppendingHistory`
- `rollsBackTheFrameWhenItsHistoryCannotBeWritten`
- `returnsBoundedBatchesInBusinessIdOrder`
- `allowsTheSameExternalValueOnDifferentFrames`
- `preservesTheOriginalCreationTimestampOnEdit`

### FrameIndexRebuildIntegrationTest

MariaDB and OpenSearch integration · verified index publication. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameIndexRebuildIntegrationTest.java).

- `publishesVerifiedRebuildsThroughTheAlias`

### FrameIndexStartupIntegrationTest

MariaDB and OpenSearch integration · health, outage isolation, catch-up, search deadline, and pending outbox gauges. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameIndexStartupIntegrationTest.java).

- `backendStartsAndPublishesItsFirstIndexWhenOpenSearchRecovers`

### FrameSearchApiIntegrationTest

MariaDB and OpenSearch integration · search semantics, facets, and cursor stability. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameSearchApiIntegrationTest.java).

- `searchesTextWithTyposAndRanksExactNamesFirst`
- `searchesFrameIdsPostcodesAndExternalReferences`
- `appliesEachFilterAndCombinesRepeatedValues`
- `sortsByFullUpdatePrecisionAndBreaksTiesByFrameId`
- `returnsExactTotalsAndSelfExcludingFacetsIndependentOfPaging`
- `readsEveryRegionWhenTheFirstAggregationTruncatesBuckets`
- `cursorKeepsItsSnapshotWhenNewFramesArePublishedThroughTheAlias`

### FrameSearchCursorTest

Backend unit · cursor expiry and sort value precision. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameSearchCursorTest.java).

- `expiresAtTheSnapshotDeadlineAndKeepsNumericSortValuesExact`

### FrameSearchSyncStoreIntegrationTest

MariaDB and OpenSearch integration · atomic outbox, replay, stale delivery, and rebuild catch-up. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameSearchSyncStoreIntegrationTest.java).

- `rollbackRemovesTheFrameHistoryAndOutboxEntryTogether`
- `linkPeersGetTheirOwnOutboxVersions`
- `openSearchRejectsAnActualStaleDocumentAfterTheNewerVersion`
- `eitherBulkVersionConflictOrSuccessAcknowledgesOnlyThatItem` (also checks the permanent-failure gauge)
- `deliveryCatchesAFrameCreatedBehindTheBackfillCursor`

### CsvFrameReaderTest

Backend unit · legacy-value transformation, validation, and link rules. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/CsvFrameReaderTest.java).

- `readsRealLegacyRowsAfterAnOptionalUtf8Bom`
- `readsWinterTimestampsAtTheGmtOffset`
- `rejectsMissingUnknownDuplicateAndBlankHeadersButDoesNotRequireIgnoredHeaders`
- `marksEveryOccurrenceOfADuplicateFrameIdInvalid`
- `rejectsOnlyNewFrameIdsInTheApplicationReservedRange`
- `acceptsBlankCoordinatePairsAndReportsPartialOrOutOfRangePairsAsRowIssues`
- `appliesTheApiStatusReasonRuleToImportedRows`
- `reportsAnUnknownFormatBeforeLinkGroupsAreBuilt`
- `keepsInvalidScalarValuesOutOfIssueMessages`
- `removesLegacySelfLinksAndBuildsConnectedLinkGroups`
- `requiresEachLinkedPeerToExistOrBeAValidRowInTheFile`
- `rejectsBothInFileEndpointsWhenTheirLinkDeclarationsDisagree`

### FrameImportPlannerTest

Backend unit · transaction grouping for linked rows. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/FrameImportPlannerTest.java).

- `mergesRowsThatAreCurrentlyLinkedEvenWhenTheCsvRemovesTheLink`
- `mergesRowsConnectedThroughTheSameExistingPeer`

### FullInventoryImportIntegrationTest

MariaDB integration · supplied CSV, idempotency, and partial success. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/FullInventoryImportIntegrationTest.java).

- `importsCanonicalInventoryIdempotentlyThenUpdatesOnlyChangedBusinessState`
- `importsEveryOtherFrameWhenOneLatitudeIsInvalid`
- `rejectsBothOccurrencesOfAFrameIdDuplicatedInsideTheFile`
- `rejectsANewFrameIdAtTheApplicationReservedBoundary`

### ImportApiIntegrationTest

MariaDB integration · multipart API, report lifecycle, partial success, and attribution. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportApiIntegrationTest.java).

- `acceptsProcessesAndReportsARealCsvThenLeavesAnIdenticalReimportUnchanged`
- `completesWithErrorsWhileCommittingIndependentValidRows`
- `capsTheStructuredIssueListWithoutChangingTheInvalidRowCount`
- `rejectsInvalidHeadersAndOversizedFilesBeforeCreatingAJob`
- `rejectsAnInvalidActorOrMissingFileAndReturnsNotFoundForUnknownJobs`
- `carriesAnonymousAttributionFromSubmissionIntoHistory`

### ImportFileStorageTest

Backend unit · file size, staging cleanup, and filenames in a temporary directory. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportFileStorageTest.java).

- `enforcesTheByteLimitWhileStagingAndRemovesThePartialFile`
- `cleanupOnlyDeletesServiceOwnedImportFiles`
- `storesOnlyASafeBaseName`

### ImportJobStoreIntegrationTest

MariaDB integration · persisted recovery, counts, rollback, and import ordering. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportJobStoreIntegrationTest.java).

- `persistsTheLifecycleOutcomeCountsAndStructuredIssues`
- `startupRecoveryFailsInterruptedJobsAndRemovesTheirStagedUploads`
- `rollsBackFrameHistoryAndOutcomeCountsAsOneGroupTransaction`
- `timestampsImportAfterTheEditThatHeldItsLock`

### ImportMvcTest

Web slice · multipart binding and accepted Import Job response. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportMvcTest.java).

- `acceptsAMultipartFileAndReturnsThePendingJobLocation`
- `rejectsACsvSentUnderTheWrongMultipartField`

### ImportTaskQueueTest

Backend unit · single worker and bounded queue. [Source](../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportTaskQueueTest.java).

- `runsOneTaskAtATimeAndBoundsThePendingQueueAtTen`
- `givesEachWorkerTaskItsOwnJobAndSubmissionRequestIds`

## Frontend

### App.test.tsx

[Source](../src/frontend/src/App.test.tsx).

**Frontend workflow · direct entry, navigation, and route errors**

- opens %s with its breadcrumbs and active rail link
- redirects the root and follows the new frame and rail links
- links frame actions and the parent breadcrumb using the same frame ID
- shows a not-found page with a link back to frames

**Frontend workflow · authoritative frame detail and recent history**

- shows the overview, explicit missing values, and the first three events
- shows an unknown-frame state for a 404

**Frontend workflow · draft creation, server validation, and edit conflicts**

- maps nested server validation errors to their fields and keeps the draft
- checks coordinate pairs and ranges before saving
- opens the authoritative detail after creating an incomplete draft
- keeps input and the original edit validator when a concurrent write returns 412
- shows the saved edit while fetching a fresh validator for reopening the form

**Frontend workflow · frame changes, pagination, and import report navigation**

- renders labelled diffs, London timestamps, and links import jobs
- keeps an empty text audit value distinct from a missing value
- requests the source in the URL and loads older events with its cursor
- retries a failed history request and shows an empty filtered page

**Frontend workflow · file limits, progress, partial success, and error states**

- renders the four report counts, rows to fix, warnings, and truncation
- rejects an oversized drop and accepts exactly 10 MiB, then polls to completion
- shows structured bad-file errors in the red banner

**Frontend workflow · URL filters, search results, and cursor recovery**

- retries an unavailable search with the same filters and shows an empty result
- renders server rows and writes selected facets to the URL
- debounces search text before updating the URL
- uses the next cursor and recovers from expiry with filters intact

**Frontend workflow · actor selection and attribution**

- defaults to Guest and restores the saved name on remount
- keeps Guest active after saving an invalid name
- provides the saved actor to a route making a write

### client.test.ts

[Source](../src/frontend/src/api/client.test.ts).

**Frontend HTTP client · safe errors, request reference, and cancellation**

- preserves ProblemDetail fields and uses the actual HTTP status
- uses a safe fallback for %s (malformed problem JSON or HTML)
- reports unreadable success responses
- reports a network failure without an HTTP status
- forwards the signal and preserves cancellation

**Frontend HTTP client · requests, responses, and validators**

- encodes repeated search filters, zero bounds, and opaque cursors
- round-trips a 64-bit site number as a JSON number and preserves the create validator
- rejects a rounded numeric input before sending a write
- sends the strong edit validator and actor
- uses the frame history and options endpoints
- uploads a multipart file and keeps its job location

## Compose and browser smoke

- Run [`bash scripts/smoke.sh`](../scripts/smoke.sh) against a disposable Compose project. It exercises the packaged stack via nginx with the supplied CSV, authoritative frame detail, search, draft creation, conditional edit, and history. Use `SMOKE_FRONTEND_URL` and `SMOKE_BACKEND_URL` when the project uses alternate host ports.
- The [README smoke walkthrough](../README.md#smoke-test) covers search, browser navigation and direct-route reload, and creating and editing a draft with history.
