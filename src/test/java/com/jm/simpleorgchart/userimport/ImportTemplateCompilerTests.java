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
				headerSource(headers("Name", "Email", "Role", "Admin")));

		assertThat(mappings.managerEmailTemplate()).isNull();
		assertThat(mappings.teamNameTemplate()).isNull();
		assertThat(mappings.supplierNameTemplate()).isNull();
		assertThat(mappings.administratorMapping())
				.isEqualTo(new CompiledAdministratorMapping.Column(3, "Admin", null));
	}

	@Test
	void compilesAFixedAdministratorValueWithoutAColumn() {
		CompiledImportMappings mappings = mappings(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, null, false),
				headerSource(headers("Name", "Email", "Role")));

		assertThat(mappings.administratorMapping()).isEqualTo(new CompiledAdministratorMapping.Fixed(false));
	}

	@Test
	void retainsDirectHeaderAndPositionalAdministratorColumns() {
		CompiledImportMappings headerMappings = mappings(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Admin"),
				headerSource(headers("Name", "Email", "Role", "Admin")));
		CompiledImportMappings positionalMappings = mappings(
				new UserImportMappings("#{1}", "#{2}", "#{3}", null, null, null, "#{4}"), dataSource(4));

		assertThat(headerMappings.administratorMapping())
				.isEqualTo(new CompiledAdministratorMapping.Column(3, "Admin", null));
		assertThat(positionalMappings.administratorMapping())
				.isEqualTo(new CompiledAdministratorMapping.Column(3, null, 4));
	}

	@Test
	void rejectsBothAdministratorMappingModes() {
		MappingCompilationResult result = compiler.compile(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Admin", true),
				headerSource(headers("Name", "Email", "Role", "Admin")));

		assertThat(rejected(result)).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.MULTIPLE_ADMINISTRATOR_MAPPINGS);
			assertThat(issue.field()).isEqualTo(UserImportField.IS_ADMIN);
			assertThat(issue.message())
					.isEqualTo("Administrator mapping must use either a source column or a fixed value");
		});
	}

	@Test
	void reportsMissingWhenNeitherModeIsPresent() {
		MappingCompilationResult result = compiler.compile(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, null, null),
				headerSource(headers("Name", "Email", "Role")));

		assertThat(rejected(result)).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.MISSING_MAPPING);
			assertThat(issue.field()).isEqualTo(UserImportField.IS_ADMIN);
		});
	}

	@Test
	void rejectsMissingRequiredMappingsInTargetFieldOrder() {
		MappingCompilationResult result = compiler.compile(
				new UserImportMappings(null, null, null, null, null, null, null), headerSource(headers("Admin")));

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
				headerSource(headers("Name", "Email", "Role", "Admin")));
		assertThat(rejected(result)).singleElement().satisfies(issue -> {
			assertThat(issue.field()).isEqualTo(UserImportField.IS_ADMIN);
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.INVALID_TEMPLATE);
		});

		MappingCompilationResult unknown = compiler.compile(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Unknown"),
				headerSource(headers("Name", "Email", "Role", "Admin")));
		assertThat(rejected(unknown)).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.UNKNOWN_DIRECT_COLUMN);
			assertThat(issue.sourceHeader()).isEqualTo("Unknown");
		});
	}

	@Test
	void acceptsOneThousandCodeUnitsAndRejectsOneThousandAndOne() {
		assertThat(compiler.compile(requiredMappings("x".repeat(1_000)), headerSource(headers("Email", "Role", "Admin"))))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(requiredMappings("x".repeat(1_001)), headerSource(headers("Email", "Role", "Admin")))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void acceptsAOneThousandCodeUnitDirectColumnAndRejectsOneThousandAndOne() {
		String atLimit = "A".repeat(1_000);
		String overLimit = "A".repeat(1_001);

		assertThat(compiler.compile(new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, atLimit),
				headerSource(headers("Name", "Email", "Role", atLimit))))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, overLimit),
				headerSource(headers("Name", "Email", "Role", overLimit)))))
				.singleElement()
				.extracting(UserImportIssue::field, UserImportIssue::code)
				.containsExactly(UserImportField.IS_ADMIN, UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void acceptsOneHundredTokensAndRejectsOneHundredAndOne() {
		ParsedImportSource source = headerSource(headers("Name", "Email", "Role", "Admin"));

		assertThat(compiler.compile(requiredMappings("{Name}".repeat(100)), source))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(requiredMappings("{Name}".repeat(101)), source)))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void distinguishesALiteralHashHeaderFromAOneBasedPosition() {
		ParsedImportSource source = headerSource(List.of("#2", "Second", "Email", "Role", "Admin"));

		assertThat(render("{#2}", source, row("named", "position", "email", "role", "false")))
				.isEqualTo("named");
		assertThat(render("#{2}", source, row("named", "position", "email", "role", "false")))
				.isEqualTo("position");
	}

	@Test
	void preservesEscapedBracesFollowingAHashInHeaderMode() {
		ParsedImportSource source = headerSource(List.of("Name", "Email", "Role", "Admin"));
		CsvImportRow row = row("Ada", "email", "role", "false");

		assertThat(render("#{{1}}", source, row)).isEqualTo("#{1}");
		assertThat(render("#{{{Name}}}", source, row)).isEqualTo("#{Ada}");
	}

	@Test
	void preservesEscapedBracesFollowingAHashInDataMode() {
		ParsedImportSource source = dataSource(4);
		CompiledImportTemplate template = mappings(requiredPositionalMappings("#{{1}}"), source).fullNameTemplate();

		assertThat(rendered(template.render(row("first", "email", "role", "false"), javaStripPolicy(200))))
				.isEqualTo("#{1}");
	}

	@Test
	void mixesNamedAndPositionalReferencesInHeaderMode() {
		ParsedImportSource source = headerSource(List.of("First", "Second", "Email", "Role", "Admin"));

		assertThat(render("{First}/#{2}", source, row("named", "position", "email", "role", "false")))
				.isEqualTo("named/position");
	}

	@Test
	void dataModeRejectsNamedReferencesButAcceptsPositions() {
		assertThat(rejected(compiler.compile(requiredPositionalMappings("{Name}"), dataSource(4))))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.HEADER_REFERENCE_NOT_ALLOWED);
		assertThat(compiler.compile(requiredPositionalMappings("#{1}"), dataSource(4)))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
	}

	@Test
	void acceptsTheFirstAndFinalOneBasedPositions() {
		ParsedImportSource source = dataSource(4);
		CompiledImportTemplate template = mappings(requiredPositionalMappings("#{1}/#{4}"), source).fullNameTemplate();

		assertThat(rendered(template.render(row("first", "second", "third", "final"), javaStripPolicy(200))))
				.isEqualTo("first/final");
	}

	@Test
	void rejectsNonCanonicalAndMalformedPositionalReferences() {
		for (String reference : List.of("#{0}", "#{01}", "#{-1}", "#{ 1}", "#{1.0}", "#{", "#{}", "#{x}",
				"#{2147483648}")) {
			List<UserImportIssue> issues = rejected(compiler.compile(requiredMappings(reference),
					headerSource(headers("Email", "Role", "Admin"))));

			assertThat(issues).as(reference).singleElement().satisfies(issue -> {
				assertThat(issue.code()).isEqualTo(UserImportIssueCode.INVALID_COLUMN_REFERENCE);
				assertThat(issue.sourceHeader()).isNull();
				assertThat(issue.sourceColumn()).isNull();
			});
		}
	}

	@Test
	void reportsOutOfRangePositionsAsOneBasedSourceColumns() {
		List<UserImportIssue> issues = rejected(compiler.compile(requiredPositionalMappings("#{5}"), dataSource(4)));

		assertThat(issues).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.COLUMN_OUT_OF_RANGE);
			assertThat(issue.sourceHeader()).isNull();
			assertThat(issue.sourceColumn()).isEqualTo(5);
		});
	}

	@Test
	void countsPositionalReferencesAgainstTheTemplateTokenLimit() {
		ParsedImportSource source = headerSource(headers("Email", "Role", "Admin"));

		assertThat(compiler.compile(requiredMappings("#{1}".repeat(100)), source))
				.isInstanceOf(MappingCompilationResult.Compiled.class);
		assertThat(rejected(compiler.compile(requiredMappings("#{1}".repeat(101)), source)))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.MAPPING_TOO_COMPLEX);
	}

	@Test
	void directAdminColumnAcceptsOnlyACompletePositionalReference() {
		CompiledImportMappings mappings = mappings(
				new UserImportMappings("#{1}", "#{2}", "#{3}", null, null, null, "#{4}"), dataSource(4));

		assertThat(mappings.administratorMapping())
				.isEqualTo(new CompiledAdministratorMapping.Column(3, null, 4));

		List<UserImportIssue> issues = rejected(compiler.compile(
				new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "prefix #{2}"),
				headerSource(headers("Name", "Email", "Role", "Admin"))));
		assertThat(issues).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.INVALID_COLUMN_REFERENCE);
			assertThat(issue.field()).isEqualTo(UserImportField.IS_ADMIN);
		});
	}

	@Test
	void dataModeDirectAdminHeaderIsRejectedWithoutInventingAHeader() {
		List<UserImportIssue> issues = rejected(compiler.compile(
				new UserImportMappings("#{1}", "#{2}", "#{3}", null, null, null, "Admin"), dataSource(4)));

		assertThat(issues).singleElement().satisfies(issue -> {
			assertThat(issue.code()).isEqualTo(UserImportIssueCode.HEADER_REFERENCE_NOT_ALLOWED);
			assertThat(issue.sourceHeader()).isNull();
			assertThat(issue.sourceColumn()).isNull();
		});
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
		MappingCompilationResult result = compiler.compile(requiredMappings(fullNameTemplate),
				headerSource(headers("Name", "Email", "Role", "Admin")));
		assertThat(rejected(result)).singleElement().satisfies(issue -> {
			assertThat(issue.field()).isEqualTo(UserImportField.FULL_NAME);
			assertThat(issue.code()).isEqualTo(code);
		});
	}

	private CompiledImportTemplate compiled(String template, List<String> headers) {
		return mappings(requiredMappings(template), headerSource(withRequiredHeaders(headers))).fullNameTemplate();
	}

	private CompiledImportMappings mappings(UserImportMappings mappings, ParsedImportSource source) {
		MappingCompilationResult result = compiler.compile(mappings, source);
		if (result instanceof MappingCompilationResult.Compiled compiled) {
			return compiled.mappings();
		}
		fail("Expected compiled mappings but got rejection: " + result);
		throw new AssertionError("unreachable");
	}

	private static UserImportMappings requiredMappings(String fullNameTemplate) {
		return new UserImportMappings(fullNameTemplate, "{Email}", "{Role}", null, null, null, "Admin");
	}

	private static UserImportMappings requiredPositionalMappings(String fullNameTemplate) {
		return new UserImportMappings(fullNameTemplate, "#{2}", "#{3}", null, null, null, "#{4}");
	}

	private String render(String template, ParsedImportSource source, CsvImportRow row) {
		CompiledImportTemplate compiled = mappings(requiredMappings(template), source).fullNameTemplate();
		return rendered(compiled.render(row, javaStripPolicy(200)));
	}

	private static ParsedImportSource headerSource(List<String> headers) {
		return new ParsedImportSource(FirstRow.HEADER, headers, headers.size(),
				List.of(new CsvImportRow(2, java.util.Collections.nCopies(headers.size(), ""))));
	}

	private static ParsedImportSource dataSource(int columnCount) {
		return new ParsedImportSource(FirstRow.DATA, List.of(), columnCount,
				List.of(new CsvImportRow(1, java.util.Collections.nCopies(columnCount, ""))));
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
