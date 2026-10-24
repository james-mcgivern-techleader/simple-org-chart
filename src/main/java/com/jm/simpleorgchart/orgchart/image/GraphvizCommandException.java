package com.jm.simpleorgchart.orgchart.image;

public final class GraphvizCommandException extends RuntimeException {
	public enum Reason { START_FAILED, TIMED_OUT, STDOUT_LIMIT, STDERR_LIMIT, INTERRUPTED, IO_FAILED }

	private final Reason reason;

	public GraphvizCommandException(Reason reason) {
		super("Graphviz command: " + reason);
		this.reason = reason;
	}

	public Reason reason() { return reason; }
}
