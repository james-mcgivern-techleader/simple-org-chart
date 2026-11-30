package com.jm.simpleorgchart.orgchart.image;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import com.jm.simpleorgchart.orgchart.OrgChartNode;

/** Pure presentation of the complete forest supplied by the domain service. */
@Component
public final class OrgChartDotBuilder {

	private static final Comparator<OrgChartNode> BY_ID = Comparator.comparing(node -> node.id().toString());
	// The 195 pt table leaves 169 pt after border/padding; retain 4 pt for ink overhang/rounding.
	private static final int TEXT_WIDTH_POINTS = 165;
	private static final int CONTRACTOR_MARKER_EM_UNITS = 2300; // Two 0.8 em diamonds + two 0.35 em spaces.

	public String build(List<OrgChartNode> roots) {
		// SVG dimensions use points. Avoid a second DPI scale: 195 pt is 260 CSS px in the browser.
		var dot = new StringBuilder("""
				digraph org_chart {
				  graph [rankdir=TB, dpi=72, outputorder=edgesfirst, splines=polyline, ordering=out, nodesep=0.520833, ranksep=0.729167, pad=0.25];
				  node [shape=plain, fontname="DejaVu Sans"];
				  edge [arrowhead=none, color="#98a2b8", penwidth=1.125];
				  org_root [shape=point, width=0, height=0, label="", style=invis];
				""");
		var pending = new ArrayDeque<Entry>();
		pushSorted(pending, roots, "org_root");
		var nodes = new ArrayList<OrgChartNode>();
		while (!pending.isEmpty()) {
			Entry entry = pending.pop();
			OrgChartNode node = entry.node();
			String id = id(node);
			dot.append("  ").append(entry.parentId()).append(" -> ").append(id);
			if (entry.parentId().equals("org_root")) dot.append(" [style=invis]");
			dot.append(";\n");
			nodes.add(node);
			pushSorted(pending, node.reports(), id);
		}
		for (OrgChartNode node : nodes) appendCard(dot, node);
		return dot.append("}\n").toString();
	}

	private static void pushSorted(ArrayDeque<Entry> pending, List<OrgChartNode> nodes, String parentId) {
		List<OrgChartNode> sorted = nodes.stream().sorted(BY_ID).toList();
		for (int index = sorted.size() - 1; index >= 0; index--) pending.push(new Entry(sorted.get(index), parentId));
	}

	private static String id(OrgChartNode node) {
		return "position_" + node.id().toString().replace("-", "");
	}

	private static void appendCard(StringBuilder dot, OrgChartNode node) {
		String background = node.team() == null ? "#ffffff" : node.team().getColour();
		// Colour is an attribute, never free-form HTML; reject invalid persisted data without echoing it.
		if (background == null || !background.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Invalid team colour");
		boolean vacant = node.occupant() == null;
		String name = vacant ? "Vacant" : display(node.occupant().getFullName(), (node.visibleSupplierName() != null) ? 30 : 34,
				48, (node.visibleSupplierName() != null) ? CONTRACTOR_MARKER_EM_UNITS : 0);
		if (!vacant && (node.visibleSupplierName() != null)) name = "◆ " + name + " ◆";
		dot.append("  ").append(id(node)).append(" [class=\"employee-card\", label=<<FONT COLOR=\"")
				.append(textColour(background)).append("\"><TABLE WIDTH=\"195\" HEIGHT=\"129\" FIXEDSIZE=\"TRUE\"")
				.append(" STYLE=\"").append(vacant ? "ROUNDED,DASHED" : "ROUNDED").append("\" BORDER=\"1\" COLOR=\"#c5d0f3\" CELLBORDER=\"0\" CELLSPACING=\"0\" CELLPADDING=\"12\" BGCOLOR=\"")
				.append(background).append("\"><TR><TD><TABLE BORDER=\"0\" CELLBORDER=\"0\" CELLSPACING=\"0\" CELLPADDING=\"0\">");
		appendRow(dot, name, "12", true, false);
		appendRow(dot, node.jobRole() == null ? null : display(node.jobRole().getName(), 34, 39, 0), "9.75", true, false);
		appendRow(dot, vacant || node.visibleEmail() == null ? null : display(node.visibleEmail(), 34, 36, 0), "9", false, false);
		appendRow(dot, vacant || node.visibleSupplierName() == null ? null : display(node.visibleSupplierName(), 34, 36, 0), "9", false, true);
		dot.append("<TR><TD HEIGHT=\"19\"> </TD></TR></TABLE></TD></TR></TABLE></FONT>>];\n");
	}

	private static void appendRow(StringBuilder dot, String text, String size, boolean bold, boolean right) {
		if (text == null || text.isEmpty()) {
			dot.append("<TR><TD HEIGHT=\"21\"> </TD></TR>");
			return;
		}
		dot.append("<TR><TD HEIGHT=\"21\" ALIGN=\"").append(right ? "RIGHT" : "LEFT")
				.append("\"><FONT POINT-SIZE=\"").append(size).append("\">");
		if (bold) dot.append("<B>");
		dot.append(text);
		if (bold) dot.append("</B>");
		dot.append("</FONT></TD></TR>");
	}

	private static String display(String text, int maximumLength, int fontSizeQuarterPoints, int reservedEmUnits) {
		String normalized = text.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ');
		String fitted = fit(normalized, maximumLength, fontSizeQuarterPoints, reservedEmUnits);
		return fitted.replace("&", "&amp;").replace("\"", "&quot;").replace("'", "&#39;")
				.replace("\\", "&#92;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static String fit(String text, int maximumLength, int fontSizeQuarterPoints, int reservedEmUnits) {
		// Integer thousandths of an em keep layout decisions deterministic without host font measurement.
		int available = TEXT_WIDTH_POINTS * 4000 / fontSizeQuarterPoints - reservedEmUnits;
		String lengthLimited = truncateToCodePoints(text, maximumLength);
		if (lengthLimited.codePoints().map(OrgChartDotBuilder::advanceEmUnits).sum() <= available) {
			return lengthLimited;
		}
		String widthCandidate = lengthLimited.endsWith("…")
				? lengthLimited.substring(0, lengthLimited.length() - 1)
				: lengthLimited;
		int used = advanceEmUnits('…');
		int end = 0;
		while (end < widthCandidate.length()) {
			int codePoint = widthCandidate.codePointAt(end);
			int next = end + Character.charCount(codePoint);
			int advance = advanceEmUnits(codePoint);
			if (used + advance > available) break;
			used += advance;
			end = next;
		}
		return widthCandidate.substring(0, end) + "…";
	}

	static String truncateToCodePoints(String text, int maximumLength) {
		if (text.codePointCount(0, text.length()) <= maximumLength) return text;
		int end = text.offsetByCodePoints(0, maximumLength - 1);
		return text.substring(0, end) + "…";
	}

	private static int advanceEmUnits(int codePoint) {
		// Conservative ceilings across DejaVu Sans regular/bold 2.37. The largest font advance is
		// 4129/2048 em (<2.1); W is 2259/2048 (<1.15). Unknown code points take the full ceiling.
		// Source: github.com/dejavu-fonts/dejavu-fonts/tree/version_2_37/src
		// Packaged Graphviz visual fixtures remain the oracle for actual shaping and font fallback.
		if (codePoint == '…') return 1000;
		if (codePoint == '◆') return 800;
		if (codePoint == ' ' || codePoint == 'i' || codePoint == 'l' || codePoint == 'j') return 350;
		if ("I.,:;'|".indexOf(codePoint) >= 0) return 400;
		if ("frt!()".indexOf(codePoint) >= 0) return 500;
		if (codePoint >= '0' && codePoint <= '9') return 700;
		if (codePoint == 'M' || codePoint == 'w') return 1050;
		if (codePoint >= 'a' && codePoint <= 'z' && codePoint != 'm') return 750;
		if (codePoint >= 'A' && codePoint <= 'Z' && codePoint != 'W') return 900;
		return codePoint >= 32 && codePoint <= 126 ? 1150 : 2100;
	}

	private static String textColour(String background) {
		double red = linearChannel(background.substring(1, 3));
		double green = linearChannel(background.substring(3, 5));
		double blue = linearChannel(background.substring(5, 7));
		return 0.2126 * red + 0.7152 * green + 0.0722 * blue > 0.179 ? "#000000" : "#ffffff";
	}

	private static double linearChannel(String hex) {
		double channel = Integer.parseInt(hex, 16) / 255.0;
		return channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
	}

	private record Entry(OrgChartNode node, String parentId) { }
}
