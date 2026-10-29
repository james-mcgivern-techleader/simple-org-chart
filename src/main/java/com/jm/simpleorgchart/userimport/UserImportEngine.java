package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparing;

import java.util.ArrayList;
import java.util.List;

/** Evaluates an import against an immutable snapshot without applying any changes. */
public final class UserImportEngine {

	public ImportEvaluation evaluate(UserImportRequest request) {
		CsvParsingResult parsing = new CsvImportParser().parse(request.csvBytes(), request.firstRow());
		if (parsing instanceof CsvParsingResult.Rejected(List<UserImportIssue> issues2)) {
			return new ImportEvaluation.Rejected(issues2);
		}
		ParsedImportSource source = ((CsvParsingResult.Parsed) parsing).source();
		MappingCompilationResult compilation = new ImportTemplateCompiler().compile(request.mappings(), source.headers());
		if (compilation instanceof MappingCompilationResult.Rejected(List<UserImportIssue> issues1)) {
			return new ImportEvaluation.Rejected(issues1);
		}
		CompiledImportMappings mappings = ((MappingCompilationResult.Compiled) compilation).mappings();
		ProcessedImportRows rows = new ImportRowProcessor().process(
				source, mappings, request.existingEmailStrategy(), request.snapshot());
		ResolvedImportCatalogues catalogues = new ImportCatalogueResolver().resolve(rows.candidates(), request.snapshot());
		ReportingResolution reporting = new ProposedStateAssembler().assemble(catalogues, request.snapshot());

		List<UserImportIssue> issues = new ArrayList<>(rows.issues());
		if (reporting instanceof ReportingResolution.Rejected(List<UserImportIssue> issues1)) {
			issues.addAll(issues1);
		}
		issues.addAll(new AdministratorImportPolicy().validate(request.actorId(), request.snapshot(), catalogues.candidates()));
		if (!issues.isEmpty()) {
			return new ImportEvaluation.Rejected(issues);
		}

        assert reporting instanceof ReportingResolution.Resolved;
        ProposedOrganisation organisation = ((ReportingResolution.Resolved) reporting).organisation();
		List<ProposedUser> changed = organisation.users().stream()
				.filter(user -> user.sourceRecord() != null)
				.sorted(comparing(ProposedUser::sourceRecord))
				.toList();
		List<ProposedUser> newUsers = changed.stream()
				.filter(user -> user.reference() instanceof UserImportReference.Proposed).toList();
		List<ProposedUser> replacements = changed.stream()
				.filter(user -> user.reference() instanceof UserImportReference.Existing).toList();
		return new ImportEvaluation.Accepted(new UserImportProposal(organisation, catalogues.proposedJobRoles(),
				catalogues.proposedTeams(), newUsers, replacements));
	}
}
