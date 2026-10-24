package com.jm.simpleorgchart.orgchart.image;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

public interface GraphvizCommandExecutor {
	Result execute(Request request);

	record Request(List<String> command, byte[] stdin, Instant deadline, int stdoutLimit,
			int stderrLimit, Duration terminationGrace) {
		public Request {
			command = List.copyOf(command);
		}
	}

	record Result(int exitCode, byte[] stdout, byte[] stderr, Duration elapsed) { }
}
