package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;

class UserImportCatalogueReviewFactoryTests {

	@Test
	void joinsCanonicalResolvedReferencesAndPreservesProposedItemOrder() {
		TeamImportReference.Proposed platform = new TeamImportReference.Proposed("platform");
		TeamImportReference.Proposed research = new TeamImportReference.Proposed("research");
		JobRoleImportReference.Proposed engineer = new JobRoleImportReference.Proposed("engineer");
		JobRoleImportReference.Proposed scientist = new JobRoleImportReference.Proposed("scientist");
		ResolvedImportCatalogues catalogues = new ResolvedImportCatalogues(
				List.of(
						candidate(5, platform, scientist),
						candidate(2, research, engineer),
						candidate(3, platform, engineer),
						candidate(4, new TeamImportReference.Existing(id(40)),
								new JobRoleImportReference.Existing(id(50)))),
				List.of(
						new ProposedTeam(research, "Research", "#ffffff", 2),
						new ProposedTeam(platform, "Platform", "#ffffff", 3)),
				List.of(
						new ProposedJobRole(engineer, "Engineer", 2),
						new ProposedJobRole(scientist, "Scientist", 5)));

		UserImportCatalogueReview review = new UserImportCatalogueReviewFactory().create(catalogues, List.of(
				row(5, UserImportRowAction.CREATE),
				row(2, UserImportRowAction.CREATE),
				row(3, UserImportRowAction.CREATE),
				row(4, UserImportRowAction.CREATE)));

		assertThat(review.newTeams()).containsExactly(
				new UserImportTeamReview("Research", "#ffffff", 1),
				new UserImportTeamReview("Platform", "#ffffff", 2));
		assertThat(review.newJobRoles()).containsExactly(
				new UserImportJobRoleReview("Engineer", 2),
				new UserImportJobRoleReview("Scientist", 1));
	}

	@Test
	void countsOnlyFinalCreateAndReplaceRows() {
		TeamImportReference.Proposed platform = new TeamImportReference.Proposed("platform");
		JobRoleImportReference.Proposed engineer = new JobRoleImportReference.Proposed("engineer");
		ResolvedImportCatalogues catalogues = new ResolvedImportCatalogues(
				List.of(
						candidate(2, platform, engineer),
						candidate(3, platform, engineer),
						candidate(4, platform, engineer),
						candidate(5, platform, engineer)),
				List.of(new ProposedTeam(platform, "Platform", "#ffffff", 2)),
				List.of(new ProposedJobRole(engineer, "Engineer", 2)));

		UserImportCatalogueReview review = new UserImportCatalogueReviewFactory().create(catalogues, List.of(
				row(2, UserImportRowAction.CREATE),
				row(3, UserImportRowAction.REPLACE),
				row(4, UserImportRowAction.INVALID),
				row(5, UserImportRowAction.SKIP)));

		assertThat(review.newTeams()).containsExactly(
				new UserImportTeamReview("Platform", "#ffffff", 2));
		assertThat(review.newJobRoles()).containsExactly(
				new UserImportJobRoleReview("Engineer", 2));
	}

	private static ResolvedImportCandidate candidate(
			long recordNumber,
			TeamImportReference team,
			JobRoleImportReference jobRole) {
		return new ResolvedImportCandidate(recordNumber, null, "User " + recordNumber,
				EmailAddress.of("user" + recordNumber + "@example.com"), null,
				team, jobRole, null, Set.of(USER));
	}

	private static UserImportRowResult row(long recordNumber, UserImportRowAction action) {
		return new UserImportRowResult(recordNumber, action, null,
				new UserImportRowValues("User " + recordNumber, "user" + recordNumber + "@example.com",
						null, null, null, null, false),
				List.of(), List.of());
	}

	private static UUID id(long value) {
		return new UUID(0, value);
	}
}
