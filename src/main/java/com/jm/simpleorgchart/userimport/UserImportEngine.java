package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparing;

import java.util.ArrayList;
import java.util.List;

/** Evaluates an import against an immutable snapshot without applying any changes. */
public final class UserImportEngine {

	public ImportEvaluation evaluate(UserImportRequest request) {
		CsvParsingResult parsing = new CsvImportParser().parse(request.csvBytes());
		if (parsing instanceof CsvParsingResult.Rejected rejected) {
			return new ImportEvaluation.Rejected(rejected.issues());
		}
		ParsedCsv csv = ((CsvParsingResult.Parsed) parsing).csv();
		MappingCompilationResult compilation = new ImportTemplateCompiler().compile(request.mappings(), csv.headers());
		if (compilation instanceof MappingCompilationResult.Rejected rejected) {
			return new ImportEvaluation.Rejected(rejected.issues());
		}
		CompiledImportMappings mappings = ((MappingCompilationResult.Compiled) compilation).mappings();
		ProcessedImportRows rows = new ImportRowProcessor().process(
				csv, mappings, request.existingEmailStrategy(), request.snapshot());
		ResolvedImportCatalogues catalogues = new ImportCatalogueResolver().resolve(rows.candidates(), request.snapshot());
		ReportingResolution reporting = new ProposedStateAssembler().assemble(catalogues, request.snapshot());

		List<UserImportIssue> issues = new ArrayList<>(rows.issues());
		if (reporting instanceof ReportingResolution.Rejected rejected) {
			issues.addAll(rejected.issues());
		}
		issues.addAll(new AdministratorImportPolicy().validate(request.actorId(), request.snapshot(), catalogues.candidates()));
		if (!issues.isEmpty()) {
			return new ImportEvaluation.Rejected(issues);
		}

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
