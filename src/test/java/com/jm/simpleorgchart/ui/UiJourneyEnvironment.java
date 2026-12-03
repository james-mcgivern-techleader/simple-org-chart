package com.jm.simpleorgchart.ui;

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selenide.closeWebDriver;
import static com.codeborne.selenide.Selenide.open;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.ComposeContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.LogUtils;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.WebDriverRunner;
import com.github.dockerjava.api.DockerClient;

public final class UiJourneyEnvironment implements BeforeAllCallback, AfterAllCallback, TestWatcher {

	private static final Path ARTIFACT_ROOT = Path.of("target", "ui-journey-artifacts");
	private static final Pattern OIDC_CLIENT_SECRET = Pattern.compile(
			"(?im)(\\b(?:OIDC_CLIENT_SECRET|DevOidcToolkit__Clients__\\d+__Secret)\\s*[=:]\\s*)([^\\s]+)");
	private final Runnable startCompose;
	private final Runnable closeDriver;
	private final Runnable stopCompose;
	private final ComposeContainer compose;
	private final BrowserEvidence browserEvidence;
	private final Function<String, String> serviceLogs;
	private final AtomicBoolean cleanedUp = new AtomicBoolean();

	UiJourneyEnvironment() {
		this(createComposeEnvironment());
	}

	UiJourneyEnvironment(Runnable closeDriver, Runnable stopCompose) {
		this(() -> {}, closeDriver, stopCompose, noBrowserEvidence(), null);
	}

	UiJourneyEnvironment(Runnable startCompose, Runnable closeDriver, Runnable stopCompose) {
		this(startCompose, closeDriver, stopCompose, noBrowserEvidence(), null);
	}

	UiJourneyEnvironment(Runnable startCompose, Runnable closeDriver, Runnable stopCompose,
			BrowserEvidence browserEvidence, Function<String, String> serviceLogs) {
		this.startCompose = startCompose;
		this.closeDriver = closeDriver;
		this.stopCompose = stopCompose;
		this.compose = null;
		this.browserEvidence = browserEvidence;
		this.serviceLogs = serviceLogs;
	}

	private UiJourneyEnvironment(ComposeContainer compose) {
		this.startCompose = compose::start;
		this.closeDriver = () -> closeWebDriver();
		this.stopCompose = compose::stop;
		this.compose = compose;
		this.browserEvidence = selenideBrowserEvidence();
		this.serviceLogs = composeServiceLogs(compose, DockerClientFactory.lazyClient());
	}

	static Function<String, String> composeServiceLogs(ComposeContainer compose, DockerClient docker) {
		String project = composeProject(compose);
		return service -> compose.getContainerByServiceName(service)
				.map(container -> container.getLogs())
				.orElseGet(() -> {
					if (project == null) return null;
					var containers = docker.listContainersCmd().withShowAll(true)
							.withLabelFilter(Map.of("com.docker.compose.project", project,
									"com.docker.compose.service", service)).exec();
					if (containers.isEmpty()) return null;
					return containers.stream().map(container -> LogUtils.getOutput(docker, container.getId()))
							.collect(java.util.stream.Collectors.joining(System.lineSeparator()));
				});
	}

	private static String composeProject(ComposeContainer compose) {
		try {
			// Testcontainers 2.0.5 adds a random suffix but exposes no project accessor.
			// Retain the exact name before startup; never fall back to a prefix/global query.
			String project = (String) ReflectionTestUtils.getField(compose, "project");
			return project == null || project.isBlank() ? null : project;
		}
		catch (RuntimeException ignored) {
			return null;
		}
	}

	@Override
	public void beforeAll(ExtensionContext context) {
		try {
			startCompose.run();
			if (compose == null) return;
			configureSelenide();
			open("/");
			$("body").shouldBe(visible);
		}
		catch (RuntimeException | AssertionError exception) {
			try {
				try {
					captureDiagnostics(context);
				}
				finally {
					cleanup();
				}
			}
			catch (RuntimeException | AssertionError diagnosticFailure) {
				if (diagnosticFailure != exception) exception.addSuppressed(diagnosticFailure);
			}
			throw exception;
		}
	}

	@Override
	public void afterAll(ExtensionContext context) {
		cleanup();
	}

	/** Isolated database fault injection; never adds a production endpoint or alters shared databases. */
	void executeDatabase(String sql) throws Exception {
		var database=compose.getContainerByServiceName("db").orElseThrow();
		var result=database.execInContainer("psql","-U","postgres","-d","simple_org_chart","-v","ON_ERROR_STOP=1","-c",sql);
		if(result.getExitCode()!=0)throw new AssertionError("Isolated journey database command failed: "+result.getStderr());
	}

	@Override
	public void testFailed(ExtensionContext context, Throwable cause) {
		captureDiagnostics(context);
	}

	private void captureDiagnostics(ExtensionContext context) {
		Path artifacts = ARTIFACT_ROOT.resolve(safeTestId(context.getUniqueId()));
		writeSafely(() -> Files.createDirectories(artifacts));
		captureBrowserEvidence(artifacts);
		captureServiceLogs(artifacts);
	}

	private void cleanup() {
		if (!cleanedUp.compareAndSet(false, true)) return;
		try {
			closeDriver.run();
		}
		finally {
			stopCompose.run();
		}
	}

	private static ComposeContainer createComposeEnvironment() {
		Path projectRoot = Path.of(System.getProperty("user.dir")).toAbsolutePath();
		Path baseComposeFile = projectRoot.resolve("docker-compose.yml");
		Path uiComposeFile = projectRoot.resolve("src/test/resources/ui/docker-compose.ui-tests.yml");
		return new ComposeContainer("ui-journey-" + UUID.randomUUID(), List.of(baseComposeFile.toFile(), uiComposeFile.toFile()))
				.withExposedService("selenium", 4444, Wait.forHttp("/wd/hub/status").forPort(4444).forStatusCode(200))
				.waitingFor("app", Wait.forLogMessage(".*Tomcat started on port 8080.*", 1))
				.withStartupTimeout(Duration.ofMinutes(3));
	}

	private void configureSelenide() {
		Configuration.remote = "http://" + compose.getServiceHost("selenium", 4444) + ":"
				+ compose.getServicePort("selenium", 4444) + "/wd/hub";
		Configuration.browser = "chrome";
		Configuration.baseUrl = "http://app:8080";
		// The disposable Docker hostname is not localhost. Match localhost/HTTPS secure-context
		// capabilities (notably cryptographic idempotency IDs) for this single test origin only.
		Configuration.browserCapabilities = new org.openqa.selenium.chrome.ChromeOptions()
				.addArguments("--unsafely-treat-insecure-origin-as-secure=http://app:8080");
		Configuration.timeout = Duration.ofSeconds(10).toMillis();
		Configuration.reportsFolder = ARTIFACT_ROOT.toString();
	}

	private void captureBrowserEvidence(Path artifacts) {
		if (!browserHasStarted()) return;
		writeSafely(() -> Files.write(artifacts.resolve("screenshot.png"), browserEvidence.screenshot()));
		writeSafely(() -> Files.writeString(artifacts.resolve("page-source.html"), browserEvidence.pageSource()));
		writeSafely(() -> Files.writeString(artifacts.resolve("browser-console.log"), browserEvidence.consoleLog()));
	}

	private boolean browserHasStarted() {
		try {
			return browserEvidence.hasStarted();
		}
		catch (RuntimeException ignored) {
			return false;
		}
	}

	private void captureServiceLogs(Path artifacts) {
		if (serviceLogs == null) return;
		for (String service : List.of("app", "oidc", "selenium")) {
			writeSafely(() -> {
				String logs = serviceLogs.apply(service);
				if (logs != null) Files.writeString(artifacts.resolve(service + ".log"), redactOidcClientSecrets(logs));
			});
		}
	}

	private static String redactOidcClientSecrets(String logs) {
		return OIDC_CLIENT_SECRET.matcher(logs).replaceAll("$1[REDACTED]");
	}

	private static BrowserEvidence noBrowserEvidence() {
		return new BrowserEvidence() {
			@Override
			public boolean hasStarted() {
				return false;
			}

			@Override
			public byte[] screenshot() {
				throw new IllegalStateException("WebDriver has not started");
			}

			@Override
			public String pageSource() {
				throw new IllegalStateException("WebDriver has not started");
			}

			@Override
			public String consoleLog() {
				throw new IllegalStateException("WebDriver has not started");
			}
		};
	}

	private static BrowserEvidence selenideBrowserEvidence() {
		return new BrowserEvidence() {
			@Override
			public boolean hasStarted() {
				return WebDriverRunner.hasWebDriverStarted();
			}

			@Override
			public byte[] screenshot() {
				return ((TakesScreenshot) WebDriverRunner.getWebDriver()).getScreenshotAs(OutputType.BYTES);
			}

			@Override
			public String pageSource() {
				return WebDriverRunner.source();
			}

			@Override
			public String consoleLog() {
				return WebDriverRunner.getBrowserLogs().stream().map(Object::toString)
						.collect(java.util.stream.Collectors.joining(System.lineSeparator()));
			}
		};
	}

	private static String safeTestId(String uniqueId) {
		return uniqueId.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	@FunctionalInterface
	private interface IoAction {
		void run() throws IOException;
	}

	private static void writeSafely(IoAction action) {
		try {
			action.run();
		}
		catch (IOException | RuntimeException ignored) {
			// Diagnostics must never replace the test's original failure.
		}
	}

	interface BrowserEvidence {
		boolean hasStarted();

		byte[] screenshot();

		String pageSource();

		String consoleLog();
	}
}
