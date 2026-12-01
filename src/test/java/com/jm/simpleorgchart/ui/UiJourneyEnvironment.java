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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.testcontainers.containers.ComposeContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.WebDriverRunner;

public final class UiJourneyEnvironment implements BeforeAllCallback, AfterAllCallback, TestWatcher {

	private static final Path ARTIFACT_ROOT = Path.of("target", "ui-journey-artifacts");
	private final Runnable startCompose;
	private final Runnable closeDriver;
	private final Runnable stopCompose;
	private final ComposeContainer compose;
	private final AtomicBoolean cleanedUp = new AtomicBoolean();

	UiJourneyEnvironment() {
		this(createComposeEnvironment());
	}

	UiJourneyEnvironment(Runnable closeDriver, Runnable stopCompose) {
		this(() -> {}, closeDriver, stopCompose);
	}

	UiJourneyEnvironment(Runnable startCompose, Runnable closeDriver, Runnable stopCompose) {
		this.startCompose = startCompose;
		this.closeDriver = closeDriver;
		this.stopCompose = stopCompose;
		this.compose = null;
	}

	private UiJourneyEnvironment(ComposeContainer compose) {
		this.startCompose = compose::start;
		this.closeDriver = () -> closeWebDriver();
		this.stopCompose = compose::stop;
		this.compose = compose;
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
		catch (RuntimeException exception) {
			captureDiagnostics(context);
			cleanup();
			throw exception;
		}
	}

	@Override
	public void afterAll(ExtensionContext context) {
		cleanup();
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
		Configuration.timeout = Duration.ofSeconds(10).toMillis();
		Configuration.reportsFolder = ARTIFACT_ROOT.toString();
	}

	private void captureBrowserEvidence(Path artifacts) {
		if (!WebDriverRunner.hasWebDriverStarted()) return;
		writeSafely(() -> Files.write(artifacts.resolve("screenshot.png"),
				((TakesScreenshot) WebDriverRunner.getWebDriver()).getScreenshotAs(OutputType.BYTES)));
		writeSafely(() -> Files.writeString(artifacts.resolve("page-source.html"), WebDriverRunner.source()));
		writeSafely(() -> Files.writeString(artifacts.resolve("browser-console.log"),
				WebDriverRunner.getBrowserLogs().stream().map(Object::toString).collect(java.util.stream.Collectors.joining(System.lineSeparator()))));
	}

	private void captureServiceLogs(Path artifacts) {
		if (compose == null) return;
		for (String service : List.of("app", "oidc", "selenium")) {
			writeSafely(() -> compose.getContainerByServiceName(service).ifPresent(container ->
					writeSafely(() -> Files.writeString(artifacts.resolve(service + ".log"), container.getLogs()))));
		}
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
}
