package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CommonsExecGraphvizCommandExecutorTests {
	@TempDir Path temporaryDirectory;
	private final CommonsExecGraphvizCommandExecutor executor = new CommonsExecGraphvizCommandExecutor();

	@AfterEach
	void shutdown() { executor.shutdown(); }

	@Test
	void sendsStdinAndCapturesSeparateStreams() {
		byte[] input = "<svg>private org</svg>".getBytes(StandardCharsets.UTF_8);
		var result = executor.execute(request("echo", input, 1024, 1024, Duration.ofSeconds(5)));
		assertThat(result.stdout()).isEqualTo(input);
		assertThat(new String(result.stderr(), StandardCharsets.UTF_8)).isEqualTo("diagnostic");
		assertThat(result.exitCode()).isZero();
		assertThat(result.elapsed()).isPositive().isLessThan(Duration.ofSeconds(5));
	}

	@Test
	void drainsBothPipesConcurrentlyWithoutDeadlock() {
		var result = assertTimeoutPreemptively(Duration.ofSeconds(8), () ->
				executor.execute(request("dual", new byte[0], 131072, 131072, Duration.ofSeconds(5))));
		assertThat(result.stdout()).hasSize(131072).containsOnly((byte) 'o');
		assertThat(result.stderr()).hasSize(131072).containsOnly((byte) 'e');
	}

	@Test
	void reportsFailedStdinTransferInsteadOfReturningPartialSuccess() {
		assertThatThrownBy(() -> executor.execute(request("closed-input", new byte[2 * 1024 * 1024],
				1024, 1024, Duration.ofSeconds(5))))
				.isInstanceOfSatisfying(GraphvizCommandException.class, exception -> assertThat(exception.reason())
						.isEqualTo(GraphvizCommandException.Reason.IO_FAILED));
	}

	@Test
	void returnsNonZeroExitStatus() {
		assertThat(executor.execute(request("nonzero", new byte[0], 1024, 1024,
				Duration.ofSeconds(5))).exitCode()).isEqualTo(7);
	}

	@Test
	void reportsStartFailureWithoutLeakingCommandTextOrCause() {
		var request = new GraphvizCommandExecutor.Request(List.of("/missing/private-command"),
				new byte[0], Instant.now().plusSeconds(2), 1024, 1024, Duration.ofMillis(150));
		assertThatThrownBy(() -> executor.execute(request)).isInstanceOfSatisfying(GraphvizCommandException.class,
				exception -> {
					assertThat(exception.reason()).isEqualTo(GraphvizCommandException.Reason.START_FAILED);
					assertThat(exception).hasMessageNotContaining("private-command").hasNoCause();
				});
	}

	@ParameterizedTest
	@ValueSource(strings = { "stdout", "stderr" })
	void rejectsOutputOverflowWithoutReturningPartialBytes(String mode) throws Exception {
		Path ready = temporaryDirectory.resolve(mode);
		assertThatThrownBy(() -> executor.execute(request(mode, new byte[0], 32, 32, Duration.ofSeconds(5), ready.toString())))
				.isInstanceOfSatisfying(GraphvizCommandException.class, exception -> assertThat(exception.reason())
						.isEqualTo(mode.equals("stdout") ? GraphvizCommandException.Reason.STDOUT_LIMIT
								: GraphvizCommandException.Reason.STDERR_LIMIT));
		assertStopped(readPid(ready));
		assertThat(Path.of(ready + ".terminated")).exists();
	}

	@ParameterizedTest
	@ValueSource(strings = { "block", "stubborn" })
	void timesOutBlockedStdinAndBoundsNormalThenForcedTermination(String mode) throws Exception {
		Path ready = temporaryDirectory.resolve(mode);
		var request = request(mode, new byte[2 * 1024 * 1024], 1024, 1024, Duration.ofSeconds(2), ready.toString());
		assertTimeoutPreemptively(Duration.ofSeconds(4), () -> assertThatThrownBy(() -> executor.execute(request))
				.isInstanceOfSatisfying(GraphvizCommandException.class, exception -> assertThat(exception.reason())
						.isEqualTo(GraphvizCommandException.Reason.TIMED_OUT)));
		assertStopped(readPid(ready));
		if (mode.equals("stubborn")) {
			assertThat(Files.readString(Path.of(ready + ".terminated"))).isEqualTo("normal termination requested");
		}
	}

	@Test
	void interruptionStopsTheChildAndRestoresTheCallerFlag() throws Exception {
		Path ready = temporaryDirectory.resolve("interrupt");
		var request = request("stubborn", new byte[2 * 1024 * 1024], 1024, 1024,
				Duration.ofSeconds(15), ready.toString());
		var reason = new AtomicReference<GraphvizCommandException.Reason>();
		var interrupted = new AtomicBoolean();
		Thread caller = Thread.ofPlatform().start(() -> {
			try { executor.execute(request); }
			catch (GraphvizCommandException exception) {
				reason.set(exception.reason());
				interrupted.set(Thread.currentThread().isInterrupted());
			}
		});
		long pid = awaitReady(ready);
		caller.interrupt();
		caller.join(3000);
		assertThat(caller.isAlive()).isFalse();
		assertThat(reason.get()).isEqualTo(GraphvizCommandException.Reason.INTERRUPTED);
		assertThat(interrupted).isTrue();
		assertStopped(pid);
	}

	@Test
	void concurrentFailuresRetainRenderCapacityUntilTheChildHasExited() throws Exception {
		Path ready = temporaryDirectory.resolve("concurrent-failures");
		var calls = new AtomicInteger();
		var properties = new OrgChartImageProperties("dot", Duration.ofSeconds(15), 1024, 1024,
				1, Duration.ofSeconds(2));
		var renderer = new ProcessGraphvizRenderer(properties, renderRequest -> {
			if (calls.incrementAndGet() > 1) {
				return executor.execute(request("echo", "<svg/>".getBytes(StandardCharsets.UTF_8),
						1024, 1024, Duration.ofSeconds(5)));
			}
			var command = request("stdout", new byte[0], 32, 1024, Duration.ofSeconds(15), ready.toString());
			return executor.execute(new GraphvizCommandExecutor.Request(command.command(), command.stdin(),
					command.deadline(), command.stdoutLimit(), command.stderrLimit(), Duration.ofSeconds(2)));
		});
		var failure = new AtomicReference<OrgChartRenderException.Reason>();
		var interrupted = new AtomicBoolean();
		Thread caller = Thread.ofPlatform().start(() -> {
			try { renderer.render(new byte[0]); }
			catch (OrgChartRenderException exception) {
				failure.set(exception.reason());
				interrupted.set(Thread.currentThread().isInterrupted());
			}
		});
		try {
			long pid = awaitReady(ready);
			awaitFile(Path.of(ready + ".terminated")); // The overflow thread is inside its grace wait.
			caller.interrupt(); // A second failure must not notify completion ahead of that thread.
			caller.join(150);
			assertThat(ProcessHandle.of(pid).orElseThrow().isAlive()).isTrue();
			assertThatThrownBy(() -> renderer.render(new byte[0]))
					.isInstanceOfSatisfying(OrgChartRenderException.class, exception -> assertThat(exception.reason())
							.isEqualTo(OrgChartRenderException.Reason.UNAVAILABLE));
			assertThat(calls.get()).isEqualTo(1);
			caller.join(4000);
			assertThat(caller.isAlive()).isFalse();
			assertThat(failure.get()).isEqualTo(OrgChartRenderException.Reason.UNAVAILABLE);
			assertThat(interrupted).isTrue();
			assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).isFalse();
			assertThat(renderer.render(new byte[0])).isEqualTo("<svg/>".getBytes(StandardCharsets.UTF_8));
		} finally {
			caller.interrupt();
			executor.shutdown();
			caller.join(4000);
		}
	}

	@Test
	void shutdownCompletesWhenItSnapshotsAnExecutionBetweenRegistrationAndStart() throws Exception {
		var registered = new CountDownLatch(1);
		var allowStart = new CountDownLatch(1);
		var racingExecutor = new CommonsExecGraphvizCommandExecutor(() -> {
			registered.countDown();
			try { allowStart.await(); }
			catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
		});
		var failure = new AtomicReference<GraphvizCommandException.Reason>();
		Thread work = Thread.ofPlatform().daemon(true).start(() -> {
			try { racingExecutor.execute(request("echo", new byte[0], 1024, 1024, Duration.ofSeconds(5))); }
			catch (GraphvizCommandException exception) { failure.set(exception.reason()); }
		});
		assertThat(registered.await(2, TimeUnit.SECONDS)).isTrue();
		Thread shutdown = Thread.ofPlatform().daemon(true).start(racingExecutor::shutdown);
		awaitThreadState(shutdown, Thread.State.WAITING);

		allowStart.countDown();
		work.join(2000);
		shutdown.join(2000);

		assertThat(work.isAlive()).isFalse();
		assertThat(shutdown.isAlive()).isFalse();
		assertThat(failure.get()).isEqualTo(GraphvizCommandException.Reason.IO_FAILED);
	}

	@Test
	void shutdownTerminatesActiveChildrenAndRejectsNewWork() throws Exception {
		Path ready = temporaryDirectory.resolve("shutdown");
		var request = request("stubborn", new byte[2 * 1024 * 1024], 1024, 1024,
				Duration.ofSeconds(15), ready.toString());
		var work = CompletableFuture.supplyAsync(() -> {
			try { executor.execute(request); return null; }
			catch (GraphvizCommandException exception) { return exception.reason(); }
		});
		long pid = awaitReady(ready);
		assertTimeoutPreemptively(Duration.ofSeconds(2), executor::shutdown);
		assertThat(work.get(2, TimeUnit.SECONDS)).isEqualTo(GraphvizCommandException.Reason.IO_FAILED);
		assertStopped(pid);
		assertThatThrownBy(() -> executor.execute(request)).isInstanceOf(GraphvizCommandException.class);
	}

	@Test
	void expiredDeadlineDoesNotStartAProcess() {
		Path ready = temporaryDirectory.resolve("expired");
		assertThatThrownBy(() -> executor.execute(request("block", new byte[0], 1024, 1024,
				Duration.ofSeconds(-1), ready.toString())))
				.isInstanceOfSatisfying(GraphvizCommandException.class, exception -> assertThat(exception.reason())
						.isEqualTo(GraphvizCommandException.Reason.TIMED_OUT));
		assertThat(ready).doesNotExist();
	}

	private GraphvizCommandExecutor.Request request(String mode, byte[] input, int outLimit,
			int errLimit, Duration timeout, String... arguments) {
		var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
				"-cp", System.getProperty("java.class.path"), GraphvizCommandFixtureMain.class.getName(), mode));
		command.addAll(List.of(arguments));
		return new GraphvizCommandExecutor.Request(command, input, Instant.now().plus(timeout), outLimit,
				errLimit, Duration.ofMillis(150));
	}

	private long awaitReady(Path ready) throws Exception {
		awaitFile(ready);
		return readPid(ready);
	}

	private void awaitFile(Path ready) throws Exception {
		long end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
		while ((!Files.exists(ready) || Files.size(ready) == 0) && System.nanoTime() < end) {
			Thread.sleep(10);
		}
		assertThat(ready).exists();
		assertThat(Files.size(ready)).isPositive();
	}

	private long readPid(Path ready) throws Exception { return Long.parseLong(Files.readString(ready)); }

	private void assertStopped(long pid) throws Exception {
		var process = ProcessHandle.of(pid);
		if (process.isPresent()) {
			process.get().onExit().get(2, TimeUnit.SECONDS);
			assertThat(process.get().isAlive()).isFalse();
		}
	}

	private static void awaitThreadState(Thread thread, Thread.State state) throws InterruptedException {
		long end = System.nanoTime() + Duration.ofSeconds(2).toNanos();
		while (thread.getState() != state && System.nanoTime() < end) Thread.sleep(5);
		assertThat(thread.getState()).isEqualTo(state);
	}
}
