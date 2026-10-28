package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.List;

import org.junit.jupiter.api.Test;

class ImportTemplateCompilerTests {

	private final ImportTemplateCompiler compiler = new ImportTemplateCompiler();

	@Test
	void compilesLiteralAndHeaderTokensOnce() {
		CompiledImportTemplate template = compiled("{First name} {Last name}", headers("First name", "Last name"));

		assertThat(rendered(template.render(row("Ada", "Lovelace"), javaStripPolicy(200))))
				.isEqualTo("Ada Lovelace");
	}

	@Test
	void rendersLiteralOnlySegmentsAndRepeatedReferences() {
		CompiledImportTemplate template = compiled("Employee: {Name} ({Name})", headers("Name"));

		assertThat(rendered(template.render(row("Ada"), javaStripPolicy(200))))
				.isEqualTo("Employee: Ada (Ada)");
	}

	@Test
	void resolvesStrippedHeaderTokensIgnoringCaseWithJavaComparatorSemantics() {
		CompiledImportTemplate template = compiled("{  İ  }", headers("i"));

		assertThat(rendered(template.render(row("Ada"), javaStripPolicy(200)))).isEqualTo("Ada");
	}

	@Test
	void rendersDoubledBracesAsLiteralBraces() {
		CompiledImportTemplate template = compiled("{{{Name}}}", headers("Name"));

		assertThat(rendered(template.render(row("Ada"), javaStripPolicy(200)))).isEqualTo("{Ada}");
	}

	@Test
	void permitsAbsentOptionalMappings() {
		CompiledImportMappings mappings = mappings(new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Admin"),
				headers("Name", "Email", "Role", "Admin"));

		assertThat(mappings.managerEmailTemplate()).isNull();
		assertThat(mappings.teamNameTemplate()).isNull();
		assertThat(mappings.supplierNameTemplate()).isNull();
		assertThat(mappings.isAdminColumnIndex()).isEqualTo(3);
		assertThat(mappings.isAdminHeader()).isEqualTo("Admin");
	}

	@Test
	void rejectsMissingRequiredMappingsInTargetFieldOrder() {
		MappingCompilationResult result = compiler.compile(
				new UserImportMappings(null, null, null, null, null, null, null), headers("Admin"));

		assertThat(rejected(result)).extracting(UserImportIssue::field)
				.containsExactly(UserImportField.FULL_NAME, UserImportField.EMAIL, UserImportField.JOB_ROLE_NAME,
						UserImportField.IS_ADMIN);
		assertThat(rejected(result)).extracting(UserImportIssue::code)
				.containsOnly(UserImportIssueCode.MISSING_MAPPING);
	}

	@Test
	void rejectsEveryMalformedBraceForm() {
		assertIssues("prefix }", UserImportIssueCode.INVALID_TEMPLATE);
		assertIssues("{Name", UserImportIssueCode.INVALID_TEMPLATE);
		assertIssues("{}", UserImportIssueCode.INVALID_TEMPLATE);
		assertIssues("{Na{me}}", UserImportIssueCode.INVALID_TEMPLATE);
	}

	@Test
	void rejectsUnknownAndBlankSuppliedTemplates() {
		assertIssues("{Missing}", UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER);
		assertIssues("  ", UserImportIssueCode.INVALID_TEMPLATE);
	}

	@Test
	void rejectsBracesAndUnknownNamesInDirectColumnMappings() {
		MappingCompilationResult result = compiler.compile(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "{Admin}"),
				headers("Name", "Email", "Role", "Admin"));
		assertThat(rejected(result)).singleElement().satisfies(issue -> {
			assertThat(issue.field()).isEqualTo(UserImportField.IS_ADMIN);
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.INVALID_TEMPLATE);
		});

		MappingCompilationResult unknown = compiler.compile(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Unknown"),
				headers("Name", "Email", "Role", "Admin"));
		assertThat(rejected(unknown)).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.UNKNOWN_DIRECT_COLUMN);
			assertThat(issue.sourceHeader()).isEqualTo("Unknown");
		});
	}

	@Test
	void acceptsOneThousandCodeUnitsAndRejectsOneThousandAndOne() {
		assertThat(compiler.compile(requiredMappings("x".repeat(1_000)), headers("Email", "Role", "Admin")))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(requiredMappings("x".repeat(1_001)), headers("Email", "Role", "Admin"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void acceptsAOneThousandCodeUnitDirectColumnAndRejectsOneThousandAndOne() {
		String atLimit = "A".repeat(1_000);
		String overLimit = "A".repeat(1_001);

		assertThat(compiler.compile(new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, atLimit),
				headers("Name", "Email", "Role", atLimit)))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, overLimit),
				headers("Name", "Email", "Role", overLimit))))
				.singleElement()
				.extracting(UserImportIssue::field, UserImportIssue::code)
				.containsExactly(UserImportField.IS_ADMIN, UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void acceptsOneHundredTokensAndRejectsOneHundredAndOne() {
		assertThat(compiler.compile(requiredMappings("{Name}".repeat(100)), headers("Name", "Email", "Role", "Admin")))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(requiredMappings("{Name}".repeat(101)), headers("Name", "Email", "Role", "Admin"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void boundsRenderedOutputBeforeConcatenationGrows() {
		CompiledImportTemplate template = compiled("{Large}{Large}{Large}", headers("Large"));

		assertThat(template.render(row("x".repeat(200)), javaStripPolicy(320)))
				.isInstanceOf(TemplateRenderResult.TooLong.class);
	}

	@Test
	void discardsMultiMegabyteOuterWhitespaceBeforeAssessingLength() {
		CompiledImportTemplate template = compiled("{Value}{Value}", headers("Value"));

		assertThat(rendered(template.render(row(" ".repeat(1_500_000)), javaStripPolicy(20)))).isEmpty();
		assertThat(template.render(row("x".repeat(1_500_000)), javaStripPolicy(20)))
				.isInstanceOf(TemplateRenderResult.TooLong.class);
	}

	@Test
	void preservesInternalPolicyWhitespaceAndRemovesOnlyOuterWhitespace() {
		CompiledImportTemplate template = compiled("{First}{Second}", headers("First", "Second"));

		assertThat(rendered(template.render(row("  Ada ", " Lovelace  "), javaStripPolicy(200))))
				.isEqualTo("Ada  Lovelace");
	}

	@Test
	void usesTheProvidedOuterWhitespacePredicateRatherThanAFieldSpecificRule() {
		CompiledImportTemplate template = compiled("{Value}", headers("Value"));

		TemplateRenderResult result = template.render(row("#Ada#"), new RenderedFieldPolicy(20, codePoint -> codePoint == '#'));

		assertThat(rendered(result)).isEqualTo("Ada");
	}

	private void assertIssues(String fullNameTemplate, UserImportIssueCode code) {
		MappingCompilationResult result = compiler.compile(requiredMappings(fullNameTemplate), headers("Name", "Email", "Role", "Admin"));
		assertThat(rejected(result)).singleElement().satisfies(issue -> {
			assertThat(issue.field()).isEqualTo(UserImportField.FULL_NAME);
			assertThat(issue.code()).isEqualTo(code);
		});
	}

	private CompiledImportTemplate compiled(String template, List<String> headers) {
		return mappings(requiredMappings(template), withRequiredHeaders(headers)).fullNameTemplate();
	}

	private CompiledImportMappings mappings(UserImportMappings mappings, List<String> headers) {
		MappingCompilationResult result = compiler.compile(mappings, headers);
		if (result instanceof MappingCompilationResult.Compiled compiled) {
			return compiled.mappings();
		}
		fail("Expected compiled mappings but got rejection: " + result);
		throw new AssertionError("unreachable");
	}

	private static UserImportMappings requiredMappings(String fullNameTemplate) {
		return new UserImportMappings(fullNameTemplate, "{Email}", "{Role}", null, null, null, "Admin");
	}

	private static List<String> withRequiredHeaders(List<String> headers) {
		java.util.ArrayList<String> combined = new java.util.ArrayList<>(headers);
		for (String required : List.of("Email", "Role", "Admin")) {
			if (!combined.contains(required)) {
				combined.add(required);
			}
		}
		return List.copyOf(combined);
	}

	private static List<String> headers(String... headers) {
		return List.of(headers);
	}

	private static CsvImportRow row(String... values) {
		return new CsvImportRow(2, List.of(values));
	}

	private static RenderedFieldPolicy javaStripPolicy(int maximumCodeUnits) {
		return new RenderedFieldPolicy(maximumCodeUnits, Character::isWhitespace);
	}

	private static String rendered(TemplateRenderResult result) {
		if (result instanceof TemplateRenderResult.Rendered rendered) {
			return rendered.value();
		}
		fail("Expected rendered value but got too long result");
		throw new AssertionError("unreachable");
	}

	private static List<UserImportIssue> rejected(MappingCompilationResult result) {
		if (result instanceof MappingCompilationResult.Rejected rejected) {
			return rejected.issues();
		}
		fail("Expected rejected mappings but got compiled result: " + result);
		throw new AssertionError("unreachable");
	}
}
