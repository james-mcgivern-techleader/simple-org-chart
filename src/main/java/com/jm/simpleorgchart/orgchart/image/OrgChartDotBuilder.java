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

	private static final Comparator<OrgChartNode> BY_ID = Comparator.comparing(node -> node.user().getId().toString());

	public String build(List<OrgChartNode> roots) {
		// SVG dimensions use points. Avoid a second DPI scale: 195 pt is 260 CSS px in the browser.
		var dot = new StringBuilder("""
				digraph org_chart {
				  graph [rankdir=TB, dpi=72, outputorder=edgesfirst, splines=ortho, ordering=out, nodesep=0.520833, ranksep=0.729167, pad=0.25];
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
		return "employee_" + node.user().getId().toString().replace("-", "");
	}

	private static void appendCard(StringBuilder dot, OrgChartNode node) {
		String background = node.team() == null ? "#ffffff" : node.team().getColour();
		// Colour is an attribute, never free-form HTML; reject invalid persisted data without echoing it.
		if (background == null || !background.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Invalid team colour");
		String name = display(node.user().getFullName(), node.user().isContractor() ? 30 : 34);
		if (node.user().isContractor()) name = "◆ " + name + " ◆";
		dot.append("  ").append(id(node)).append(" [class=\"employee-card\", label=<<FONT COLOR=\"")
				.append(textColour(background)).append("\"><TABLE WIDTH=\"195\" HEIGHT=\"129\" FIXEDSIZE=\"TRUE\"")
				.append(" STYLE=\"ROUNDED\" BORDER=\"1\" COLOR=\"#c5d0f3\" CELLBORDER=\"0\" CELLSPACING=\"0\" CELLPADDING=\"12\" BGCOLOR=\"")
				.append(background).append("\"><TR><TD><TABLE BORDER=\"0\" CELLBORDER=\"0\" CELLSPACING=\"0\" CELLPADDING=\"0\">");
		appendRow(dot, name, "12", true, false);
		appendRow(dot, node.jobRole() == null ? null : display(node.jobRole().getName(), 34), "9.75", true, false);
		appendRow(dot, display(node.user().getEmail().value(), 34), "9", false, false);
		appendRow(dot, node.user().getSupplierName() == null ? null : display(node.user().getSupplierName(), 34), "9", false, true);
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

	private static String display(String text, int maximumLength) {
		String normalized = text.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ');
		if (normalized.length() > maximumLength) {
			int end = maximumLength - 1;
			if (Character.isHighSurrogate(normalized.charAt(end - 1))) end--;
			normalized = normalized.substring(0, end) + "…";
		}
		return normalized.replace("&", "&amp;").replace("\"", "&quot;").replace("'", "&#39;")
				.replace("\\", "&#92;").replace("<", "&lt;").replace(">", "&gt;");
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
