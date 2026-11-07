package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static com.jm.simpleorgchart.orgimport.OrganisationImportEngineTests.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OrganisationImportReviewFactoryTests {
	final OrganisationImportEngine engine = new OrganisationImportEngine();
	final OrganisationImportReviewFactory factory = new OrganisationImportReviewFactory();

	@Test void projectsResolvedNamesLocationsAndEffectiveOverwriteFields() {
		var review = factory.create(engine.evaluate(ACTOR, document(person("Changed", "other@example.com", null, true)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		var row = review.people().getFirst();
		assertThat(row.sourceIndex()).isZero();
		assertThat(row.location()).isEqualTo("/people/0");
		assertThat(row.action()).isEqualTo(OrganisationPersonAction.REPLACE);
		assertThat(row.values().jobRole()).isEqualTo("Engineer");
		assertThat(row.values().team()).isNull();
		assertThat(row.overwriteFields()).containsExactly(OrganisationImportReviewFactory.OverwriteField.FULL_NAME,
				OrganisationImportReviewFactory.OverwriteField.TEAM, OrganisationImportReviewFactory.OverwriteField.MANAGER,
				OrganisationImportReviewFactory.OverwriteField.SUPPLIER, OrganisationImportReviewFactory.OverwriteField.ADMINISTRATOR);
	}

	@Test void retainsSafeFieldsAndRowsWhenOtherFieldsOrRowsAreInvalid() {
		var doc = new OrganisationDocumentV1(1, List.of(new OrganisationDocumentV1.TeamEntry("Safe team", "invalid secret colour")),
				List.of(new OrganisationDocumentV1.JobRoleEntry("Safe role")), List.of(
				new OrganisationDocumentV1.PersonEntry("Readable", "secret invalid email", "Engineer", null, null, null, false),
				person("Valid", "valid@example.com", "admin@example.com", false)));
		var result = engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot());
		var review = factory.create(result);
		assertThat(result.review()).isEqualTo(review);
		assertThat(review.people()).hasSize(2);
		assertThat(review.people().getFirst().action()).isEqualTo(OrganisationPersonAction.INVALID);
		assertThat(review.people().getFirst().values().fullName()).isEqualTo("Readable");
		assertThat(review.people().getFirst().values().email()).isNull();
		assertThat(review.people().get(1).action()).isEqualTo(OrganisationPersonAction.CREATE);
		assertThat(review.people().get(1).values().managerEmail()).isEqualTo("admin@example.com");
		assertThat(review.teams().getFirst().colour()).isNull();
		assertThat(review.jobRoles().getFirst().name()).isEqualTo("Safe role");
		assertThat(review.issues()).extracting(OrganisationImportIssue::message).noneMatch(message -> message.contains("secret"));
	}

	@Test void projectsUnresolvedColourAsConflictAndNoChangeAsNoOverwrites() {
		var doc = new OrganisationDocumentV1(1, List.of(new OrganisationDocumentV1.TeamEntry("EXISTING", "#ffffff")), List.of(), List.of());
		var review = factory.create(engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()));
		assertThat(review.teams().getFirst().action()).isEqualTo(OrganisationImportReviewFactory.CatalogueAction.CONFLICT);
		assertThat(review.teams().getFirst().currentColour()).isEqualTo("#000000");
		assertThat(review.teams().getFirst().colour()).isEqualTo("#ffffff");
		var export = new OrganisationExportDocumentFactory().create(snapshot().snapshot());
		var unchanged = factory.create(engine.evaluate(ACTOR, export, OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		assertThat(unchanged.people()).allSatisfy(row -> {
			assertThat(row.action()).isEqualTo(OrganisationPersonAction.NO_CHANGES);
			assertThat(row.overwriteFields()).isEmpty();
		});
	}

	@Test void duplicateKeysRemainReadableWhileTheirRowsAreInvalid() {
		var doc = new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry("Duplicate", "#123456"), new OrganisationDocumentV1.TeamEntry("DUPLICATE", "#123456")),
				List.of(), List.of(person("One", "duplicate@example.com", null, false), person("Two", "DUPLICATE@example.com", null, false)));
		var review = engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()).review();
		assertThat(review.teams()).extracting(OrganisationImportReviewFactory.CatalogueRow::name).containsExactly("Duplicate", "DUPLICATE");
		assertThat(review.people()).allSatisfy(row -> {
			assertThat(row.action()).isEqualTo(OrganisationPersonAction.INVALID);
			assertThat(row.values().email()).isEqualTo("duplicate@example.com");
		});
	}

	@Test void graphErrorsMarkRelevantRowsInvalidAndKeepGlobalErrors() {
		var review = factory.create(engine.evaluate(ACTOR, document(person("Admin", "admin@example.com", null, false)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		assertThat(review.people().getFirst().action()).isEqualTo(OrganisationPersonAction.INVALID);
		assertThat(review.people().getFirst().issues()).extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED);
		assertThat(review.issues()).extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.ADMINISTRATOR_REQUIRED);
	}
}
