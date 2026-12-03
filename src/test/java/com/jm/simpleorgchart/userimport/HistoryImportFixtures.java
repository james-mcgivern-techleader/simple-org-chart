package com.jm.simpleorgchart.userimport;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import com.jm.simpleorgchart.importworkflow.*;

/** Real parser and preview engine, without an HTTP session in history transaction tests. */
public final class HistoryImportFixtures {
    private HistoryImportFixtures() {}
    public static UserImportConfirmationCommand csv(UUID actor, String csv, RevisionedUserImportSnapshot snapshot) {
        var mappings = new UserImportMappings("{Name}", "{Email}", "{Role}", "{Manager}", "{Team}", null, null, false);
        var source = ((CsvParsingResult.Parsed)new CsvImportParser().parse(csv.getBytes(StandardCharsets.UTF_8),FirstRow.HEADER)).source();
        var result = new UserImportEngine().evaluate(source,mappings,ExistingEmailStrategy.REPLACE,actor,snapshot.snapshot());
        if(result.proposal().isEmpty())throw new AssertionError(result.issues());
        var preview = new StoredUserImportPreview(UUID.randomUUID(),actor,new UserImportPreviewSettings(FirstRow.HEADER,mappings,ExistingEmailStrategy.REPLACE),source,
                snapshot.organisationRevision(),result.rows(),result.issues(),result.newTeams(),result.newJobRoles(),result.proposedAdministratorCount(),result.proposal());
        var tag=StrongEtag.parse(UserImportPreviewEtag.from(new UserImportPreviewView(preview,snapshot.organisationRevision())));
        return new UserImportConfirmationCommand(actor,new ImportIdempotencyKey(UUID.randomUUID()),ConfirmationFingerprint.from(preview.id(),tag),tag,preview);
    }
}
