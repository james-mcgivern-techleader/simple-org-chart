package com.jm.simpleorgchart.orgchart.image;

import java.io.ByteArrayInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.annotation.PreDestroy;
import org.apache.commons.exec.CommandLine;
import org.apache.commons.exec.DefaultExecutor;
import org.apache.commons.exec.ExecuteException;
import org.apache.commons.exec.ExecuteResultHandler;
import org.apache.commons.exec.ExecuteWatchdog;
import org.apache.commons.exec.PumpStreamHandler;
import org.apache.commons.exec.Watchdog;
import org.springframework.stereotype.Component;

import com.jm.simpleorgchart.orgchart.image.GraphvizCommandException.Reason;

@Component
public final class CommonsExecGraphvizCommandExecutor implements GraphvizCommandExecutor {
	private final Set<Execution> active = ConcurrentHashMap.newKeySet();
	private final AtomicBoolean shuttingDown = new AtomicBoolean();
	private final ProcessTerminator terminator = new ProcessTerminator();
	private final Runnable afterRegistration;

	public CommonsExecGraphvizCommandExecutor() {
		this(() -> { });
	}

	CommonsExecGraphvizCommandExecutor(Runnable afterRegistration) {
		this.afterRegistration = afterRegistration;
	}

	@Override
	public Result execute(Request request) {
		long started = System.nanoTime();
		Duration remaining = Duration.between(Instant.now(), request.deadline());
		if (remaining.isNegative() || remaining.isZero()) throw new GraphvizCommandException(Reason.TIMED_OUT);
		if (shuttingDown.get()) throw new GraphvizCommandException(Reason.IO_FAILED);
		var execution = new Execution(request);
		active.add(execution);
		afterRegistration.run();
		if (shuttingDown.get()) {
			execution.fail(Reason.IO_FAILED);
			execution.finish();
			throw new GraphvizCommandException(Reason.IO_FAILED);
		}
		boolean interrupted = false;
		try {
			execution.start(remaining);
			long waitNanos = remaining.toNanos() - (System.nanoTime() - started);
			if (waitNanos <= 0 || !execution.completed.await(waitNanos, TimeUnit.NANOSECONDS)) {
				execution.fail(Reason.TIMED_OUT);
			}
		} catch (InterruptedException exception) {
			execution.fail(Reason.INTERRUPTED);
			interrupted = true;
		} catch (IOException exception) {
			execution.fail(Reason.START_FAILED);
			execution.finish();
		}
		// Cancellation requests termination; only the completion callback confirms it.
		// Keep the caller (and its renderer permit) until the child and pumps finish.
		interrupted |= execution.awaitCompletion();
		if (interrupted) {
			Thread.currentThread().interrupt();
			throw new GraphvizCommandException(Reason.INTERRUPTED);
		}
		Reason failure = execution.failure.get();
		if (failure != null) throw new GraphvizCommandException(failure);
		return new Result(execution.exitCode, execution.stdout.toByteArray(), execution.stderr.toByteArray(),
				Duration.ofNanos(System.nanoTime() - started));
	}

	@PreDestroy
	public void shutdown() {
		shuttingDown.set(true);
		var executions = active.toArray(Execution[]::new);
		for (Execution execution : executions) execution.fail(Reason.IO_FAILED);
		boolean interrupted = false;
		for (Execution execution : executions) interrupted |= execution.awaitCompletion();
		if (interrupted) Thread.currentThread().interrupt();
	}

	private final class Execution implements ExecuteResultHandler {
		private final Request request;
		private final CountDownLatch completed = new CountDownLatch(1);
		private final AtomicReference<Reason> failure = new AtomicReference<>();
		private final AtomicReference<Process> process = new AtomicReference<>();
		private final AtomicBoolean terminating = new AtomicBoolean();
		private final BoundedByteArrayOutputStream stdout;
		private final BoundedByteArrayOutputStream stderr;
		private int exitCode;

		Execution(Request request) {
			this.request = request;
			stdout = new BoundedByteArrayOutputStream(request.stdoutLimit(), () -> fail(Reason.STDOUT_LIMIT));
			stderr = new BoundedByteArrayOutputStream(request.stderrLimit(), () -> fail(Reason.STDERR_LIMIT));
		}

		@SuppressWarnings("deprecation") // Commons Exec exposes subclass constructors only through this API.
		void start(Duration remaining) throws IOException {
			var executor = new CapturingExecutor(this);
			executor.setExitValues(null); // Exit status is policy, not a process transport failure.
			var streams = new PumpStreamHandler(stdout, stderr, new ByteArrayInputStream(request.stdin())) {
				@Override
				public void setProcessInputStream(OutputStream input) {
					// Commons Exec's input pumper swallows IOExceptions; report them at our boundary.
					super.setProcessInputStream(new FilterOutputStream(input) {
						@Override
						public void write(byte[] bytes, int offset, int length) throws IOException {
							try { out.write(bytes, offset, length); }
							catch (IOException exception) { fail(Reason.IO_FAILED); throw exception; }
						}

						@Override
						public void close() throws IOException {
							try { out.close(); }
							catch (IOException exception) { fail(Reason.IO_FAILED); throw exception; }
						}
					});
				}
			};
			streams.setStopTimeout(request.terminationGrace());
			executor.setStreamHandler(streams);
			executor.setWatchdog(new ExecuteWatchdog(Math.max(1, remaining.toMillis())) {
				@Override
				public void timeoutOccured(Watchdog watchdog) { fail(Reason.TIMED_OUT); }
			});
			var command = new CommandLine(request.command().getFirst());
			request.command().stream().skip(1).forEach(argument -> command.addArgument(argument, false));
			executor.execute(command, this);
		}

		void launched(Process launched) {
			process.set(launched);
			// Cancellation can race the OS launch; retain this execution until its callback.
			if (failure.get() != null || shuttingDown.get()) {
				fail(Reason.IO_FAILED);
			}
		}

		void fail(Reason reason) {
			failure.compareAndSet(null, reason);
			terminate();
		}

		boolean awaitCompletion() {
			boolean interrupted = false;
			while (true) {
				try {
					completed.await();
					return interrupted;
				} catch (InterruptedException exception) {
					interrupted = true;
					fail(Reason.INTERRUPTED);
				}
			}
		}

		private void terminate() {
			Process launched = process.get();
			if (launched != null && terminating.compareAndSet(false, true)) {
				terminator.terminate(launched, request.terminationGrace());
			}
		}

		@Override
		public void onProcessComplete(int exitCode) {
			this.exitCode = exitCode;
			finish();
		}

		@Override
		public void onProcessFailed(ExecuteException exception) {
			fail(process.get() == null ? Reason.START_FAILED : Reason.IO_FAILED);
			Process launched = process.get();
			if (launched != null) launched.onExit().join();
			finish();
		}

		private void finish() {
			active.remove(this);
			completed.countDown();
		}
	}

	@SuppressWarnings("deprecation")
	private static final class CapturingExecutor extends DefaultExecutor {
		private final Execution execution;

		CapturingExecutor(Execution execution) { this.execution = execution; }

		@Override
		protected Process launch(CommandLine command, Map<String, String> environment, Path directory) throws IOException {
			if (execution.failure.get() != null) throw new IOException("Execution cancelled");
			Process process = super.launch(command, environment, directory);
			execution.launched(process);
			return process;
		}
	}
}
