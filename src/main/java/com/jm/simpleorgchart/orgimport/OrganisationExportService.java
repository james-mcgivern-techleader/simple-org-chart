package com.jm.simpleorgchart.orgimport;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class OrganisationExportService {

	private final OrganisationDataSnapshotReader snapshotReader;
	private final OrganisationExportDocumentFactory documentFactory;
	private final JsonMapper jsonMapper;

	public OrganisationExportService(
			OrganisationDataSnapshotReader snapshotReader,
			OrganisationExportDocumentFactory documentFactory,
			JsonMapper jsonMapper) {
		this.snapshotReader = snapshotReader;
		this.documentFactory = documentFactory;
		this.jsonMapper = jsonMapper;
	}

	public byte[] export() {
		long startedAt = System.nanoTime();
		RevisionedOrganisationDataSnapshot revisionedSnapshot = snapshotReader.read();
		OrganisationDataSnapshot snapshot = revisionedSnapshot.snapshot();
		try {
			OrganisationDocumentV1 document = documentFactory.create(snapshot);
			byte[] bytes = (jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n")
					.getBytes(UTF_8);
			if (bytes.length > OrganisationJsonLimits.MAX_BYTES) {
				throw new OrganisationExportLimitExceededException(snapshot);
			}
			OrganisationDataAudit.logExport(OrganisationDataAudit.Outcome.COMPLETED,
					OrganisationDataAudit.IssueCode.NONE, document.people().size(), document.teams().size(),
					document.jobRoles().size(), document.positions().size(), elapsedMillis(startedAt));
			return bytes;
		} catch (OrganisationExportLimitExceededException exception) {
			OrganisationDataAudit.logExport(OrganisationDataAudit.Outcome.REJECTED,
					OrganisationDataAudit.IssueCode.ORGANISATION_EXPORT_LIMIT_EXCEEDED,
					exception.people(), exception.teams(), exception.jobRoles(), exception.positions(), elapsedMillis(startedAt));
			throw exception;
		} catch (OrganisationExportIncompleteProfilesException exception) {
			OrganisationDataAudit.logExport(OrganisationDataAudit.Outcome.REJECTED,
					OrganisationDataAudit.IssueCode.ORGANISATION_EXPORT_INCOMPLETE_PROFILES,
					exception.incompleteCount(), snapshot.teams().size(), snapshot.jobRoles().size(), snapshot.positions().size(), elapsedMillis(startedAt));
			throw exception;
		} catch (JacksonException exception) {
			OrganisationDataAudit.logExport(OrganisationDataAudit.Outcome.FAILED,
					OrganisationDataAudit.IssueCode.SERIALIZATION_FAILED, 0, 0, 0, 0, elapsedMillis(startedAt));
			throw new IllegalStateException("Organisation export serialization failed", exception);
		}
	}

	private static long elapsedMillis(long startedAt) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
	}
}
