package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
	void ordersRootsAndReportsByStableUuidAndEmitsExactlyTheForestEdgesBeforeCards() {
		var a = node(1, "Zed Root", null, null, List.of(node(4), node(3)));
		var b = node(2, "Alice Root", null, null, List.of());
		String dot = new OrgChartDotBuilder().build(List.of(b, a));
		assertThat(dot.lines().filter(line -> line.contains(" -> ")).toList()).containsExactly(
				"  org_root -> employee_00000000000000000000000000000001 [style=invis];",
				"  employee_00000000000000000000000000000001 -> employee_00000000000000000000000000000003;",
				"  employee_00000000000000000000000000000001 -> employee_00000000000000000000000000000004;",
				"  org_root -> employee_00000000000000000000000000000002 [style=invis];");
		assertThat(dot.lines().filter(line -> line.contains("class=\"employee-card\"")).map(line -> line.substring(0, line.indexOf(" ["))).toList())
				.containsExactly("  employee_00000000000000000000000000000001", "  employee_00000000000000000000000000000003",
						"  employee_00000000000000000000000000000004", "  employee_00000000000000000000000000000002");
		assertThat(dot.indexOf("org_root -> employee_00000000000000000000000000000002"))
				.isLessThan(dot.indexOf("class=\"employee-card\""));
		assertThat(dot).contains("org_root [shape=point, width=0, height=0, label=\"\", style=invis]");
		assertThat(new OrgChartDotBuilder().build(List.of(
				node(1, "Zed Root", null, null, List.of(node(3), node(4))), b))).isEqualTo(dot);
	}

	@Test
	void keepsSvgPointUnitsUnscaledFor260By172CssPixelCardsInANaturalTopDownLayout() {
		String dot = new OrgChartDotBuilder().build(List.of(node(1)));
		// SVG lengths are in points: keep Graphviz's scale at 72, then the browser maps 195 pt to 260 CSS px.
		assertThat(dot).contains("rankdir=TB", "dpi=72", "outputorder=edgesfirst", "splines=ortho", "ordering=out",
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
		String dot = new OrgChartDotBuilder().build(List.of(new OrgChartNode(plain.user(), Team.create("Team", background), null, List.of())));
		assertThat(dot).contains("BGCOLOR=\"" + background + "\"", "<FONT COLOR=\"" + foreground + "\">");
	}

	@Test
	void truncatesDisplayedFieldsAt34CharactersAndReservesContractorDiamonds() {
		String longText = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
		var user = node(1, longText, longText, JobRole.create(longText), List.of());
		user.user().synchronizeEmail(EmailAddress.of("abcdefghijklmnopqrstuvwxyz0123456789@example.com"));
		String dot = new OrgChartDotBuilder().build(List.of(user, node(2, longText, null, null, List.of())));
		assertThat(dot).contains("<B>◆ ABCDEFGHIJKLMNOPQRSTUVWXYZ012… ◆</B>",
				"<B>ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456…</B>",
				">ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456…</FONT>", ">abcdefghijklmnopqrstuvwxyz0123456…</FONT>");
		assertThat(dot).doesNotContain(longText);
	}

	@Test
	void preservesExactly34CharactersWithoutEllipsis() {
		String dot = new OrgChartDotBuilder().build(List.of(node(1, "ABCDEFGHIJKLMNOPQRSTUVWXYZ01234567", null, null, List.of())));
		assertThat(dot).contains("<B>ABCDEFGHIJKLMNOPQRSTUVWXYZ01234567</B>").doesNotContain("…");
	}

	@Test
	void escapesEveryDisplayedFieldAndNormalizesNewlinesBeforeWritingHtmlLabels() {
		String hostile = "É\"\\<>&\r\nZ\nQ\rR";
		var employee = node(1, hostile, hostile, JobRole.create(hostile), List.of());
		// The domain value rejects hostile email syntax; exercise the builder boundary with the same value accessor.
		EmailAddress email = mock(EmailAddress.class);
		when(email.value()).thenReturn(hostile);
		employee.user().synchronizeEmail(email);
		String dot = new OrgChartDotBuilder().build(List.of(employee));
		assertThat(dot).contains("<B>◆ É&quot;&#92;&lt;&gt;&amp; Z Q R ◆</B>",
				"<B>É&quot;&#92;&lt;&gt;&amp; Z Q R</B>", ">É&quot;&#92;&lt;&gt;&amp; Z Q R</FONT>");
		assertThat(dot.lines().filter(line -> line.contains("class=\"employee-card\""))).hasSize(1);
		assertThat(dot).doesNotContain(hostile, "\\", "\r");
		String injection = "\"];x->y;<IMG SRC=\"x\">&";
		String injected = new OrgChartDotBuilder().build(List.of(node(1, injection, injection, JobRole.create(injection), List.of())));
		assertThat(injected).doesNotContain("<IMG", "x->y", "SRC=\"x\"")
				.contains("&quot;];x-&gt;y;&lt;IMG SRC=&quot;x&quot;&gt;&amp;");
		assertThat(injected.lines().filter(line -> line.contains(" -> "))).hasSize(1);
	}

	@Test
	void rejectsColourAttributeInjectionWithoutIncludingPayloadInFailure() {
		var employee = node(1);
		var hostile = new OrgChartNode(employee.user(), Team.create("Team", "\" href=\"secret"), null, List.of());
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

	static OrgChartNode node(int id, String name, String supplier, JobRole role, List<OrgChartNode> reports) {
		User user = User.create(name, EmailAddress.of("person@example.com"), null, null, role, supplier, Set.of(UserRole.USER));
		ReflectionTestUtils.setField(user, "id", new UUID(0, id));
		return new OrgChartNode(user, null, role, reports);
	}
}
