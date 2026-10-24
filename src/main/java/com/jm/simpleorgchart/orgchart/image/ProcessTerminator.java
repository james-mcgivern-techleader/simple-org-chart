package com.jm.simpleorgchart.orgchart.image;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

final class ProcessTerminator {
	void terminate(Process process, Duration grace) {
		// Process.destroy() also closes streams and can block behind a full stdin pipe.
		// Signal through the handle so even a child ignoring TERM gets a bounded grace.
		ProcessHandle handle = process.toHandle();
		if (!handle.isAlive()) return;
		handle.destroy();
		boolean interrupted = false;
		try {
			process.waitFor(grace.toNanos(), TimeUnit.NANOSECONDS);
		} catch (InterruptedException exception) {
			interrupted = true;
		} finally {
			if (handle.isAlive()) handle.destroyForcibly();
			if (interrupted) Thread.currentThread().interrupt();
		}
	}
}
