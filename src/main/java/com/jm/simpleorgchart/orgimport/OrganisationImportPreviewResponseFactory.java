package com.jm.simpleorgchart.orgimport;

import java.util.List;
import org.springframework.stereotype.Component;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.CatalogueAction;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.CatalogueRow;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.PersonRow;

@Component
public class OrganisationImportPreviewResponseFactory {
	public OrganisationImportPreviewResponse create(OrganisationImportPreviewView view) {
		var preview = view.preview(); var review = preview.evaluation().review();
		var catalogues = new OrganisationImportPreviewResponse.Catalogues(
				select(review.teams(), CatalogueAction.CREATE), select(review.teams(), CatalogueAction.UPDATE),
				select(review.teams(), CatalogueAction.REUSE), select(review.jobRoles(), CatalogueAction.CREATE), select(review.jobRoles(), CatalogueAction.REUSE));
		var summary = new OrganisationImportPreviewResponse.Summary(preview.document().people().size(), preview.document().teams().size(),
				preview.document().jobRoles().size(), count(review.people(), OrganisationPersonAction.CREATE), count(review.people(), OrganisationPersonAction.REPLACE),
				count(review.people(), OrganisationPersonAction.NO_CHANGES), count(review.people(), OrganisationPersonAction.SKIP), count(review.people(), OrganisationPersonAction.INVALID),
				catalogues.newTeams().size(), catalogues.recolouredTeams().size(), catalogues.reusedTeams().size(), catalogues.newJobRoles().size(),
				catalogues.reusedJobRoles().size(), review.proposedAdministratorCount(), preview.document().positions().size(),
				positionCount(review, OrganisationPositionAction.CREATE), positionCount(review, OrganisationPositionAction.UPDATE),
				positionCount(review, OrganisationPositionAction.NO_CHANGES), positionCount(review, OrganisationPositionAction.INVALID),
				review.positions().stream().filter(OrganisationImportReviewFactory.PositionRow::occupancyChanged).count(),
				review.proposedVacantPositionCount());
		return new OrganisationImportPreviewResponse(preview.id(), OrganisationImportPreviewEtag.from(view), view.valid(), view.stale(), view.confirmable(),
				preview.confirmed(), view.revalidatable(), preview.snapshot().organisationRevision(), view.currentOrganisationRevision(), preview.evaluation().issues(),
				catalogues, review.people(), review.positions(), summary);
	}
	private static long positionCount(OrganisationImportReviewFactory.Review review, OrganisationPositionAction action) {
		return review.positions().stream().filter(row -> row.action() == action).count();
	}
	private static List<CatalogueRow> select(List<CatalogueRow> rows, CatalogueAction action) { return rows.stream().filter(row -> row.action() == action).toList(); }
	private static long count(List<PersonRow> rows, OrganisationPersonAction action) { return rows.stream().filter(row -> row.action() == action).count(); }
}
