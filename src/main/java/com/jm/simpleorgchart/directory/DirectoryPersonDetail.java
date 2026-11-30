package com.jm.simpleorgchart.directory;

import java.util.List;

/** Core detail remains usable even when a relationship graph is malformed or unavailable. */
public record DirectoryPersonDetail(DirectoryPersonSummary summary, List<DirectoryFieldValue> fields,
		DirectoryRelationshipPage managerChain, DirectoryRelationshipPage directReports, DirectoryRelationshipPage peers) {
	public DirectoryPersonDetail { fields = List.copyOf(fields); }
	public String photoUrl() { return summary.photoUrl(); }
	public String fullName() { return summary.fullName(); }
	public String friendlyName() { return summary.friendlyName(); }
	public long managerCount() { return managerChain.total(); }
	public long directReportCount() { return directReports.total(); }
	public long peerCount() { return peers.total(); }
}
