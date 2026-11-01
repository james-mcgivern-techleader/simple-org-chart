package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static java.util.Comparator.comparing;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Evaluates an import against an immutable snapshot without applying any changes. */
public final class UserImportEngine {

	public ImportEvaluation evaluate(UserImportRequest request) {
		CsvParsingResult parsing = new CsvImportParser().parse(request.csvBytes(), request.firstRow());
		if (parsing instanceof CsvParsingResult.Rejected(List<UserImportIssue> issues2)) {
			return new ImportEvaluation.Rejected(issues2);
		}
		ParsedImportSource source = ((CsvParsingResult.Parsed) parsing).source();
		UserImportPreviewEvaluation preview = evaluate(source, request.mappings(), request.existingEmailStrategy(),
				request.actorId(), request.snapshot());
		return preview.proposal()
				.<ImportEvaluation>map(ImportEvaluation.Accepted::new)
				.orElseGet(() -> new ImportEvaluation.Rejected(preview.issues()));
	}

	UserImportPreviewEvaluation evaluate(
			ParsedImportSource source,
			UserImportMappings mappings,
			ExistingEmailStrategy strategy,
			UUID actorId,
			UserImportSnapshot snapshot) {
		MappingCompilationResult compilation = new ImportTemplateCompiler().compile(mappings, source);
		if (compilation instanceof MappingCompilationResult.Rejected(List<UserImportIssue> issues1)) {
			return new UserImportPreviewEvaluation(
					List.of(), issues1, List.of(), List.of(), 0, Optional.empty());
		}
		CompiledImportMappings compiledMappings = ((MappingCompilationResult.Compiled) compilation).mappings();
		ProcessedImportRows rows = new ImportRowProcessor().process(
				source, compiledMappings, strategy, snapshot);
		ResolvedImportCatalogues catalogues = new ImportCatalogueResolver().resolve(rows.candidates(), snapshot);
		ReportingResolution reporting = new ProposedStateAssembler().assemble(catalogues, snapshot);

		List<UserImportIssue> issues = new ArrayList<>(rows.issues());
		ProposedOrganisation organisation;
		if (reporting instanceof ReportingResolution.Rejected rejected) {
			issues.addAll(rejected.issues());
			organisation = rejected.organisation();
		} else {
			organisation = ((ReportingResolution.Resolved) reporting).organisation();
		}
		issues.addAll(new AdministratorImportPolicy().validate(actorId, snapshot, catalogues.candidates()));
		issues.sort(UserImportIssue.ORDER);
		Optional<UserImportProposal> proposal = issues.isEmpty()
				? Optional.of(proposal(organisation, catalogues))
				: Optional.empty();
		List<UserImportRowResult> rowResults = new ImportPreviewRowAssembler().assemble(
				rows.rows(), organisation, snapshot, issues);
		UserImportCatalogueReview catalogueReview = new UserImportCatalogueReviewFactory().create(catalogues, rowResults);
		int proposedAdministratorCount = (int) organisation.users().stream()
				.filter(user -> user.roles().contains(ADMIN))
				.count();
		return new UserImportPreviewEvaluation(rowResults, issues, catalogueReview.newTeams(),
				catalogueReview.newJobRoles(), proposedAdministratorCount, proposal);
	}

	private static UserImportProposal proposal(
			ProposedOrganisation organisation,
			ResolvedImportCatalogues catalogues) {
		List<ProposedUser> changed = organisation.users().stream()
				.filter(user -> user.sourceRecord() != null)
				.sorted(comparing(ProposedUser::sourceRecord))
				.toList();
		List<ProposedUser> newUsers = changed.stream()
				.filter(user -> user.reference() instanceof UserImportReference.Proposed).toList();
		List<ProposedUser> replacements = changed.stream()
				.filter(user -> user.reference() instanceof UserImportReference.Existing).toList();
		return new UserImportProposal(organisation, catalogues.proposedJobRoles(),
				catalogues.proposedTeams(), newUsers, replacements);
	}
}
