package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.orgchart.OrgChartNode;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

class OrgChartDotBuilderTests {

	@Test
	void mixedTreeUsesPositionIdsEvenWhenOccupiedUserIdsDiffer() {
		var leaf = new OrgChartNode(new UUID(0, 91), new UUID(0, 90), null, null, JobRole.create("Engineer"), 0, List.of(), null, null);
		var occupied = new OrgChartNode(new UUID(0, 90), null, node(1).occupant(), null, JobRole.create("Director"), 1, List.of(leaf), node(1).occupant().getEmail().value(), node(1).occupant().getSupplierName());
		String dot = new OrgChartDotBuilder().build(List.of(occupied));
		assertThat(dot).contains("position_0000000000000000000000000000005a -> position_0000000000000000000000000000005b",
				"<B>Person 1</B>", "<B>Vacant</B>", "DASHED");
		assertThat(dot).doesNotContain("position_00000000000000000000000000000001");
	}

	@Test
	void rendersVacantRootManagerAndLeafWithPositionIdentityEscapedRoleAndDashedBorders() {
		String dot = new OrgChartDotBuilder().build(GraphvizCommandFixtureMain.vacancyForest());
		assertThat(dot).contains("position_0000000000000000000000000000000b -> position_0000000000000000000000000000000c",
				"position_0000000000000000000000000000000c -> position_0000000000000000000000000000000d",
				"<B>Vacant</B>", "Lead &lt;R&amp;D&gt;", "DASHED", "#123456", "#ffffff");
		assertThat(dot).doesNotContain("person@example.com", "◆", "null");
	}

	@Test
	void ordersRootsAndReportsByStableUuidAndEmitsExactlyTheForestEdgesBeforeCards() {
		var a = node(1, "Zed Root", null, null, List.of(node(4), node(3)));
		var b = node(2, "Alice Root", null, null, List.of());
		String dot = new OrgChartDotBuilder().build(List.of(b, a));
		assertThat(dot.lines().filter(line -> line.contains(" -> ")).toList()).containsExactly(
				"  org_root -> position_00000000000000000000000000000001 [style=invis];",
				"  position_00000000000000000000000000000001 -> position_00000000000000000000000000000003;",
				"  position_00000000000000000000000000000001 -> position_00000000000000000000000000000004;",
				"  org_root -> position_00000000000000000000000000000002 [style=invis];");
		assertThat(dot.lines().filter(line -> line.contains("class=\"employee-card\"")).map(line -> line.substring(0, line.indexOf(" ["))).toList())
				.containsExactly("  position_00000000000000000000000000000001", "  position_00000000000000000000000000000003",
						"  position_00000000000000000000000000000004", "  position_00000000000000000000000000000002");
		assertThat(dot.indexOf("org_root -> position_00000000000000000000000000000002"))
				.isLessThan(dot.indexOf("class=\"employee-card\""));
		assertThat(dot).contains("org_root [shape=point, width=0, height=0, label=\"\", style=invis]");
		assertThat(new OrgChartDotBuilder().build(List.of(
				node(1, "Zed Root", null, null, List.of(node(3), node(4))), b))).isEqualTo(dot);
	}

	@Test
	void keepsSvgPointUnitsUnscaledFor260By172CssPixelCardsInANaturalTopDownLayout() {
		String dot = new OrgChartDotBuilder().build(List.of(node(1)));
		// SVG lengths are in points: keep Graphviz's scale at 72, then the browser maps 195 pt to 260 CSS px.
		assertThat(dot).contains("rankdir=TB", "dpi=72", "outputorder=edgesfirst", "splines=polyline", "ordering=out",
				"nodesep=0.520833", "ranksep=0.729167", "fontname=\"DejaVu Sans\"", "arrowhead=none",
				"WIDTH=\"195\" HEIGHT=\"129\" FIXEDSIZE=\"TRUE\"", "STYLE=\"ROUNDED\"", "BORDER=\"1\"");
		assertThat(dot).doesNotContain("ratio=", "size=\"", "tooltip=", "href=");
	}

	@Test
	void displaysDetailedCardContentsAndOmitsStaticReportControls() {
		var contractor = node(1, "Jane Smith", "Consulting Ltd", JobRole.create("Director"), List.of(node(2)));
		String dot = new OrgChartDotBuilder().build(List.of(contractor));
		assertThat(dot).contains("<B>◆ Jane Smith ◆</B>", "<B>Director</B>", ">person@example.com</FONT>",
				"ALIGN=\"RIGHT\"><FONT POINT-SIZE=\"9\">Consulting Ltd</FONT>", "POINT-SIZE=\"12\"", "POINT-SIZE=\"9.75\"");
		assertThat(dot).doesNotContain("Show ", "Hide ", "reports", "expand", "collapse", "reportCount");
	}

	@Test
	void omitsMissingRoleAndSupplierWithoutPlaceholderTextOrContractorMarkers() {
		String dot = new OrgChartDotBuilder().build(List.of(node(1)));
		assertThat(dot).contains("<B>Person 1</B>", "BGCOLOR=\"#ffffff\"", "COLOR=\"#000000\"");
		assertThat(dot).doesNotContain("◆", "null", "Unknown", "Unassigned", "ALIGN=\"RIGHT\"", "POINT-SIZE=\"9.75\"");
	}

	@ParameterizedTest
	@CsvSource({"#000000,#ffffff", "#ffffff,#000000", "#757575,#ffffff", "#767676,#000000", "#00ff00,#000000", "#0000ff,#ffffff"})
	void derivesTextColourFromRelativeLuminance(String background, String foreground) {
		var plain = node(1);
		String dot = new OrgChartDotBuilder().build(List.of(new OrgChartNode(plain.id(), null, plain.occupant(), Team.create("Team", background), null, 0, List.of(), plain.occupant().getEmail().value(), plain.occupant().getSupplierName())));
		assertThat(dot).contains("BGCOLOR=\"" + background + "\"", "<FONT COLOR=\"" + foreground + "\">");
	}

	@Test
	void truncatesDisplayedFieldsAt34CharactersAndReservesContractorDiamonds() {
		String longText = "i".repeat(36);
		var user = node(1, longText, longText, JobRole.create(longText), List.of());
		user.occupant().synchronizeEmail(EmailAddress.of("i".repeat(36) + "@example.com"));
		String dot = new OrgChartDotBuilder().build(List.of(user, node(2, longText, null, null, List.of())));
		assertThat(dot).contains("<B>◆ " + "i".repeat(29) + "… ◆</B>",
				"<B>" + "i".repeat(33) + "…</B>", ">" + "i".repeat(33) + "…</FONT>");
		assertThat(dot).doesNotContain(longText);
	}

	@Test
	void preservesExactly34NarrowCharactersWithoutEllipsis() {
		String dot = new OrgChartDotBuilder().build(List.of(node(1, "i".repeat(34), null, null, List.of())));
		assertThat(dot).contains("<B>" + "i".repeat(34) + "</B>").doesNotContain("…");
	}

	@Test
	void countsSupplementaryCharactersAsSingleCodePointsAtThe34CharacterLimit() {
		String supplementary = "😀";
		assertThat(OrgChartDotBuilder.truncateToCodePoints(supplementary.repeat(34), 34))
				.isEqualTo(supplementary.repeat(34));
		assertThat(OrgChartDotBuilder.truncateToCodePoints(supplementary.repeat(35), 34))
				.isEqualTo(supplementary.repeat(33) + "…");
	}

	@Test
	void fitsWideNamesRolesEmailsAndSuppliersInsideTheirPointBudgets() {
		String dot = new OrgChartDotBuilder().build(wideGlyphForest());
		// Hand-derived bounds for the 165 pt usable width, including a 1 em ellipsis:
		// name: (11 × 1.15 + 1) × 12 = 163.8 pt; role: (13 × 1.15 + 1) × 9.75 = 155.5125 pt;
		// email/supplier: (15 × 1.15 + 1) × 9 = 164.25 pt.
		assertThat(dot).contains("<FONT POINT-SIZE=\"12\"><B>WWWWWWWWWWW…</B>",
				"<FONT POINT-SIZE=\"9.75\"><B>WWWWWWWWWWWWW…</B>",
				"<FONT POINT-SIZE=\"9\">mmmmmmmmmmmmmmm…</FONT>",
				"ALIGN=\"RIGHT\"><FONT POINT-SIZE=\"9\">WWWWWWWWWWWWWWW…</FONT>");
		// Two diamonds and two spaces cost 2.3 em: (9 × 1.15 + 1 + 2.3) × 12 = 163.8 pt.
		assertThat(dot).contains("<B>◆ WWWWWWWWW… ◆</B>");
		assertThat(dot).doesNotContain("W".repeat(16), "m".repeat(16));
	}

	@Test
	void fitsBeforeTheCharacterLimitAndRetainsTextThatFitsWithoutAnUnnecessaryEllipsis() {
		String dot = new OrgChartDotBuilder().build(List.of(node(1, "WWWWWWWWWWW", null, null, List.of()),
				node(2, "WWWWWWWWWWWW", null, null, List.of())));
		assertThat(dot).contains("<B>WWWWWWWWWWW</B>", "<B>WWWWWWWWWWW…</B>")
				.doesNotContain("<B>WWWWWWWWWWWW</B>");
	}

	@Test
	void reservesWorstCaseWidthForUnknownNonAsciiGlyphs() {
		// U+1671 is the widest advance in the DejaVu Sans Bold source (4129 / 2048 em).
		String wide = "\u1671".repeat(34);
		String dot = new OrgChartDotBuilder().build(List.of(node(1, wide, wide, JobRole.create(wide), List.of())));
		// Conservative 2.1 em per unknown code point; these literals include marker/ellipsis budgets.
		assertThat(dot).contains("<B>◆ \u1671\u1671\u1671\u1671… ◆</B>",
				"<FONT POINT-SIZE=\"9.75\"><B>\u1671\u1671\u1671\u1671\u1671\u1671\u1671…</B>",
				"<FONT POINT-SIZE=\"9\">\u1671\u1671\u1671\u1671\u1671\u1671\u1671\u1671…</FONT>");
	}

	@Test
	void escapesEveryDisplayedFieldAndNormalizesNewlinesBeforeWritingHtmlLabels() {
		String hostile = "É\"\\<>&\r\ni\ni\ri";
		var employee = node(1, hostile, hostile, JobRole.create(hostile), List.of());
		// Exercise the presentation boundary with an explicitly projected hostile string.
		employee = withVisibleEmail(employee, hostile);
		String dot = new OrgChartDotBuilder().build(List.of(employee));
		assertThat(dot).contains("<B>◆ É&quot;&#92;&lt;&gt;&amp; i i i ◆</B>",
				"<B>É&quot;&#92;&lt;&gt;&amp; i i i</B>", ">É&quot;&#92;&lt;&gt;&amp; i i i</FONT>");
		assertThat(dot.lines().filter(line -> line.contains("class=\"employee-card\""))).hasSize(1);
		assertThat(dot).doesNotContain(hostile, "\\", "\r");
		String injection = "\";x->y;<B X='z'>&";
		String injected = new OrgChartDotBuilder().build(List.of(node(1, injection, injection, JobRole.create(injection), List.of())));
		assertThat(injected).doesNotContain("<B X", "x->y", "X='z'")
				.contains("&quot;;x-&gt;y;&lt;B X=&#39;z&#39;&gt;&amp;");
		assertThat(injected.lines().filter(line -> line.contains(" -> "))).hasSize(1);
	}

	@Test
	void rejectsColourAttributeInjectionWithoutIncludingPayloadInFailure() {
		var employee = node(1);
		var hostile = new OrgChartNode(employee.id(), null, employee.occupant(), Team.create("Team", "\" href=\"secret"), null, 0, List.of(), employee.occupant().getEmail().value(), employee.occupant().getSupplierName());
		assertThatThrownBy(() -> new OrgChartDotBuilder().build(List.of(hostile)))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid team colour");
	}

	@Test
	void traversesDeepForestsWithoutUsingTheJavaCallStack() {
		OrgChartNode root = node(10000);
		for (int i = 9999; i >= 1; i--) root = node(i, "Person", null, null, List.of(root));
		String dot = new OrgChartDotBuilder().build(List.of(root));
		assertThat(dot.lines().filter(line -> line.contains("class=\"employee-card\""))).hasSize(10000);
		assertThat(dot.lines().filter(line -> line.contains(" -> ") && !line.contains("style=invis"))).hasSize(9999);
	}

	static OrgChartNode node(int id) { return node(id, "Person " + id, null, null, List.of()); }

	/** Shared with the planned packaged Graphviz visual regressions: adjacent wide-text cards. */
	static List<OrgChartNode> wideGlyphForest() {
		String wide = "W".repeat(34);
		var employee = node(1, wide, null, JobRole.create(wide), List.of());
		var contractor = node(2, wide, wide, JobRole.create(wide), List.of());
		String email = "m".repeat(34) + "@example.com";
		return List.of(withVisibleEmail(employee, email), withVisibleEmail(contractor, email));
	}

	private static OrgChartNode withVisibleEmail(OrgChartNode node, String email) {
		return new OrgChartNode(node.id(), node.managerPositionId(), node.occupant(), node.team(), node.jobRole(),
				node.reportCount(), node.reports(), email, node.visibleSupplierName());
	}

	static OrgChartNode node(int id, String name, String supplier, JobRole role, List<OrgChartNode> reports) {
		User user = role == null
				? User.provision(name, EmailAddress.of("person@example.com"), Set.of(UserRole.USER))
				: User.create(name, EmailAddress.of("person@example.com"), new UUID(0, id), supplier,
						Set.of(UserRole.USER));
		if (role == null && supplier != null) ReflectionTestUtils.setField(user, "supplierName", supplier);
		ReflectionTestUtils.setField(user, "id", new UUID(0, id));
		return new OrgChartNode(new UUID(0, id), null, user, null, role, reports.size(), reports, user.getEmail().value(), user.getSupplierName());
	}
}
