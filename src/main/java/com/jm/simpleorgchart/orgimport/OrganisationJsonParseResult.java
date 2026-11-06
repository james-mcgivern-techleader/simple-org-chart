package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Objects;

public sealed interface OrganisationJsonParseResult permits OrganisationJsonParseResult.Accepted,
		OrganisationJsonParseResult.Rejected {

	record Accepted(OrganisationDocumentV1 document) implements OrganisationJsonParseResult {

		public Accepted {
			document = Objects.requireNonNull(document, "Document is required");
		}
	}

	record Rejected(List<OrganisationImportIssue> issues) implements OrganisationJsonParseResult {

		public Rejected {
			issues = List.copyOf(Objects.requireNonNull(issues, "Issues are required"));
			if (issues.isEmpty()) {
				throw new IllegalArgumentException("Rejected result requires at least one issue");
			}
		}
	}
}
