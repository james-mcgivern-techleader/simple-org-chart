package com.jm.simpleorgchart.orgchart.image;

public final class OrgChartRenderException extends RuntimeException {
	public enum Reason { UNAVAILABLE, TIMEOUT }

	private final Reason reason;

	public OrgChartRenderException(Reason reason) {
		super("Org chart renderer: " + reason);
		this.reason = reason;
	}

	public Reason reason() { return reason; }
}
