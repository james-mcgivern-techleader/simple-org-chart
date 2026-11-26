package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.*;
import static com.jm.simpleorgchart.user.UserRole.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;

class UserImportPositionTests {
    private static final UUID PERSON = new UUID(0, 1), POSITION = new UUID(0, 11), REPORT = new UUID(0, 12), ROLE = new UUID(0, 21);
    private static final UserImportMappings MAPPINGS = new UserImportMappings("{Name}", "{Email}", "{Role}", "{Manager}", null, null, null, true);

    @Test void createResolvesForwardManagerToItsProposalLocalPositionDeterministically() {
        String rows = "New,new@example.com,Engineer,manager@example.com\nManager,manager@example.com,Engineer,actor@example.com\n";
        UserImportProposal proposal = accepted(rows, ExistingEmailStrategy.ERROR, snapshot(true));
        ProposedUser person = proposal.organisation().findByEmail(EmailAddress.of("new@example.com")).orElseThrow();
        ProposedUser manager = proposal.organisation().findByEmail(EmailAddress.of("manager@example.com")).orElseThrow();
        assertThat(person.position()).isInstanceOf(PositionImportReference.Proposed.class);
        assertThat(proposal.organisation().findPosition(person.position()).orElseThrow().manager()).isEqualTo(manager.position());
        assertThat(proposal.organisation().positions()).hasSize(4);
        assertThat(proposal).isEqualTo(accepted(rows, ExistingEmailStrategy.ERROR, snapshot(true)));
    }

    @Test void replacePreservesPositionAndVacantReportWhileSkipPreservesBothAggregates() {
        UserImportProposal replaced = accepted("Changed,actor@example.com,Architect,\n", ExistingEmailStrategy.REPLACE, snapshot(true));
        ProposedUser actor = replaced.replacements().getFirst();
        assertThat(actor.position()).isEqualTo(new PositionImportReference.Existing(POSITION));
        assertThat(replaced.organisation().findPosition(new PositionImportReference.Existing(REPORT)).orElseThrow().manager()).isEqualTo(actor.position());
        assertThat(replaced.organisation().findPosition(actor.position()).orElseThrow().jobRole()).isEqualTo(new JobRoleImportReference.Proposed("architect"));
        UserImportProposal skipped = accepted("Changed,actor@example.com,Architect,\n", ExistingEmailStrategy.SKIP, snapshot(true));
        assertThat(skipped.replacements()).isEmpty();
        assertThat(skipped.organisation().users().getFirst().fullName()).isEqualTo("Actor");
        assertThat(skipped.organisation().findPosition(actor.position()).orElseThrow().jobRole()).isEqualTo(new JobRoleImportReference.Existing(ROLE));
    }

    @Test void replacingPositionlessProvisionedPersonCreatesExactlyOnePosition() {
        UserImportProposal proposal = accepted("Actor,actor@example.com,Engineer,\n", ExistingEmailStrategy.REPLACE, snapshot(false));
        assertThat(proposal.replacements().getFirst().position()).isInstanceOf(PositionImportReference.Proposed.class);
        assertThat(proposal.organisation().positions()).hasSize(1);
    }

    @Test void managerWithoutPositionIsRejected() {
        assertThat(((ImportEvaluation.Rejected) evaluate("New,new@example.com,Engineer,actor@example.com\n", ExistingEmailStrategy.ERROR, snapshot(false))).issues()).extracting(UserImportIssue::code).contains(UserImportIssueCode.MANAGER_NOT_FOUND);
    }

    @Test void wholeGraphIncludesVacantPositionsWhenDetectingCycles() {
        UserImportSnapshot snapshot = new UserImportSnapshot(snapshot(true).users(), List.of(new ImportPositionSnapshot(POSITION, REPORT, null, ROLE), new ImportPositionSnapshot(REPORT, POSITION, null, ROLE)), List.of(), snapshot(true).jobRoles());
        assertThat(((ImportEvaluation.Rejected) evaluate("Actor,actor@example.com,Engineer,\n", ExistingEmailStrategy.SKIP, snapshot)).issues()).extracting(UserImportIssue::code).contains(UserImportIssueCode.REPORTING_CYCLE);
    }

    @Test void snapshotRejectsDuplicateOccupancyAndMissingPosition() {
        ImportUserSnapshot duplicate = new ImportUserSnapshot(new UUID(0, 2), "Other", EmailAddress.of("other@example.com"), POSITION, null, Set.of(USER), UserOnboardingState.COMPLETE);
        assertThatThrownBy(() -> new UserImportSnapshot(List.of(snapshot(true).users().getFirst(), duplicate), snapshot(true).positions(), List.of(), snapshot(true).jobRoles())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UserImportSnapshot(List.of(duplicate), List.of(), List.of(), snapshot(true).jobRoles())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void integrityRejectsTwoPeopleOccupyingTheSamePosition() {
        UserImportProposal original = accepted("New,new@example.com,Engineer,\n", ExistingEmailStrategy.ERROR, snapshot(true));
        ProposedUser added = original.newUsers().getFirst();
        ProposedUser colliding = new ProposedUser(added.reference(), added.sourceRecord(), added.fullName(), added.email(), original.organisation().users().getFirst().position(), added.supplierName(), added.roles(), added.onboardingState());
        UserImportProposal invalid = new UserImportProposal(new ProposedOrganisation(List.of(original.organisation().users().getFirst(), colliding), original.organisation().positions()), original.newJobRoles(), original.newTeams(), List.of(colliding), List.of());
        assertThatThrownBy(() -> new UserImportProposalIntegrityValidator().validate(invalid)).isInstanceOf(InvalidUserImportProposalException.class);
    }

    @Test void createCannotFillAnExistingVacancyEvenInATamperedProposal() {
        UserImportProposal original = accepted("New,new@example.com,Engineer,\n", ExistingEmailStrategy.ERROR, snapshot(true));
        ProposedUser added = original.newUsers().getFirst();
        PositionImportReference vacancy = new PositionImportReference.Existing(REPORT);
        ProposedUser filling = new ProposedUser(added.reference(), added.sourceRecord(), added.fullName(), added.email(), vacancy, null, added.roles(), added.onboardingState());
        ProposedPosition occupiedVacancy = new ProposedPosition(vacancy, added.sourceRecord(), null, null, new JobRoleImportReference.Existing(ROLE));
        UserImportProposal invalid = new UserImportProposal(new ProposedOrganisation(List.of(original.organisation().users().getFirst(), filling), List.of(original.organisation().positions().getFirst(), occupiedVacancy)), List.of(), List.of(), List.of(filling), List.of());
        assertThatThrownBy(() -> new UserImportProposalIntegrityValidator().validate(invalid)).isInstanceOf(InvalidUserImportProposalException.class);
    }

    @Test void appliedValidationIncludesVacanciesAndUnresolvedPositionReferences() {
        UserImportProposal proposal = accepted("Actor,actor@example.com,Engineer,\n", ExistingEmailStrategy.SKIP, snapshot(true));
        AppliedUserImportReferences refs = new AppliedUserImportReferences(java.util.Map.of(), java.util.Map.of(), java.util.Map.of(), java.util.Map.of());
        UserImportSnapshot missingVacancy = new UserImportSnapshot(snapshot(true).users(), List.of(snapshot(true).positions().getFirst()), List.of(), snapshot(true).jobRoles());
        assertThatThrownBy(() -> new AppliedUserImportValidator().validate(proposal, refs, missingVacancy)).isInstanceOf(InvalidUserImportProposalException.class);
        assertThatThrownBy(() -> refs.requirePositionId(new PositionImportReference.Proposed(EmailAddress.of("new@example.com")))).isInstanceOf(InvalidUserImportProposalException.class).hasMessage("User import proposal is invalid");
    }

    static UserImportSnapshot snapshot(boolean occupied) {
        return new UserImportSnapshot(List.of(new ImportUserSnapshot(PERSON, "Actor", EmailAddress.of("actor@example.com"), occupied ? POSITION : null, null, Set.of(USER, ADMIN), occupied ? UserOnboardingState.COMPLETE : UserOnboardingState.PROVISIONED)), occupied ? List.of(new ImportPositionSnapshot(POSITION, null, null, ROLE), new ImportPositionSnapshot(REPORT, POSITION, null, ROLE)) : List.of(), List.of(), List.of(new ImportJobRoleSnapshot(ROLE, "Engineer")));
    }
    private static ImportEvaluation evaluate(String rows, ExistingEmailStrategy strategy, UserImportSnapshot snapshot) {
        return new UserImportEngine().evaluate(new UserImportRequest(("Name,Email,Role,Manager\n" + rows).getBytes(StandardCharsets.UTF_8), MAPPINGS, strategy, PERSON, snapshot));
    }
    private static UserImportProposal accepted(String rows, ExistingEmailStrategy strategy, UserImportSnapshot snapshot) {
        ImportEvaluation result = evaluate(rows, strategy, snapshot);
        assertThat(result).isInstanceOf(ImportEvaluation.Accepted.class);
        return ((ImportEvaluation.Accepted) result).proposal();
    }
}
