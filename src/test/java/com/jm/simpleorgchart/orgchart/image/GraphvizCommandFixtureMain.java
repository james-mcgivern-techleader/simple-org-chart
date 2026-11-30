package com.jm.simpleorgchart.orgchart.image;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.orgchart.OrgChartNode;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;

/** A real child JVM; no shell or Graphviz installation is involved. */
public final class GraphvizCommandFixtureMain {
	public static void main(String[] args) throws Exception {
		switch (args[0]) {
			case "vacancy-dot" -> System.out.print(new OrgChartDotBuilder().build(vacancyForest()));
			case "echo" -> {
				System.in.transferTo(System.out);
				System.err.print("diagnostic");
			}
			case "dual" -> {
				Thread error = Thread.startVirtualThread(() -> fill(System.err, (byte) 'e', 131072));
				fill(System.out, (byte) 'o', 131072);
				error.join();
			}
			case "stdout", "stderr" -> {
				prepareStubbornChild(args[1]);
				fill(args[0].equals("stdout") ? System.out : System.err, (byte) 'x', 65536);
				Thread.sleep(30000);
			}
			case "nonzero" -> { System.err.print("private diagnostic"); System.exit(7); }
			case "closed-input" -> {
				System.in.close();
				System.out.print("<svg/>");
				Thread.sleep(500);
			}
			case "block", "stubborn" -> {
				if (args[0].equals("stubborn")) {
					prepareStubbornChild(args[1]);
				} else {
					Files.writeString(Path.of(args[1]), Long.toString(ProcessHandle.current().pid()));
				}
				Thread.sleep(30000); // Deliberately never consume stdin.
			}
			default -> throw new IllegalArgumentException("Unknown fixture mode");
		}
	}

	static List<OrgChartNode> vacancyForest() {
		var role = JobRole.create("Lead <R&D>");
		var leaf = new OrgChartNode(new UUID(0, 13), new UUID(0, 12), null, null, role, 0, List.of(), null, null);
		var manager = new OrgChartNode(new UUID(0, 12), new UUID(0, 11), null,
				Team.create("Dark", "#123456"), role, 1, List.of(leaf), null, null);
		return List.of(new OrgChartNode(new UUID(0, 11), null, null, null, role, 1, List.of(manager), null, null));
	}

	private static void prepareStubbornChild(String ready) throws IOException {
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			try {
				Files.writeString(Path.of(ready + ".terminated"), "normal termination requested");
				Thread.sleep(30000);
			} catch (IOException | InterruptedException ignored) { }
		}));
		Files.writeString(Path.of(ready), Long.toString(ProcessHandle.current().pid()));
	}

	private static void fill(OutputStream stream, byte value, int length) {
		try {
			byte[] bytes = new byte[length];
			Arrays.fill(bytes, value);
			stream.write(bytes);
			stream.flush();
		} catch (IOException exception) {
			throw new IllegalStateException(exception);
		}
	}
}
