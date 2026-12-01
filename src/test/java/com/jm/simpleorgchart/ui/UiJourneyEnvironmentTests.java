package com.jm.simpleorgchart.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtensionContext;

class UiJourneyEnvironmentTests {

	@Test
	void closesWebDriverBeforeComposeAndOnlyOnce() {
		List<String> closedResources = new ArrayList<>();
		UiJourneyEnvironment environment = new UiJourneyEnvironment(
				() -> closedResources.add("web driver"), () -> closedResources.add("compose"));

		environment.afterAll(context("cleanup-order"));
		environment.afterAll(context("cleanup-order"));

		assertThat(closedResources).containsExactly("web driver", "compose");
	}

	@Test
	void createsASanitizedTestSpecificArtifactDirectoryWhenATestFails() throws Exception {
		String testId = "[engine:junit-jupiter]/[class:Ui Journey]/[method:failed?]";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", "_engine_junit-jupiter___class_Ui_Journey___method_failed__");
		UiJourneyEnvironment environment = new UiJourneyEnvironment(() -> {}, () -> {});

		delete(artifactDirectory);
		try {
			environment.testFailed(context(testId), new AssertionError("Expected browser evidence"));

			assertThat(artifactDirectory).isDirectory();
		}
		finally {
			delete(artifactDirectory);
		}
	}

	@Test
	void doesNotHideStartupFailureWhenBrowserConsoleLogsAreUnavailable() throws Exception {
		String testId = "unsupported-console-logs";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", testId);
		List<String> closedResources = new ArrayList<>();
		UiJourneyEnvironment environment = environmentWith(
				() -> { throw new IllegalStateException("Compose did not start"); },
				() -> closedResources.add("web driver"), () -> closedResources.add("compose"),
				new UiJourneyEnvironment.BrowserEvidence() {
					@Override
					public boolean hasStarted() {
						return true;
					}

					@Override
					public byte[] screenshot() {
						return new byte[] { 1, 2, 3 };
					}

					@Override
					public String pageSource() {
						return "<html/>";
					}

					@Override
					public String consoleLog() {
						throw new UnsupportedOperationException("Browser console logs are unavailable");
					}
				}, service -> null);

		delete(artifactDirectory);
		try {
			assertThatThrownBy(() -> environment.beforeAll(context(testId)))
					.isInstanceOf(IllegalStateException.class)
					.hasMessage("Compose did not start");

			assertThat(artifactDirectory.resolve("screenshot.png")).exists();
			assertThat(artifactDirectory.resolve("page-source.html")).exists();
			assertThat(artifactDirectory.resolve("browser-console.log")).doesNotExist();
			assertThat(artifactNames(artifactDirectory)).noneMatch(name ->
					name.contains("environment") || name.contains("secret"));
			assertThat(closedResources).containsExactly("web driver", "compose");
		}
		finally {
			delete(artifactDirectory);
		}
	}

	@Test
	void doesNotHideStartupFailureWhenBrowserStateCannotBeRead() throws Exception {
		String testId = "unreadable-browser-state";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", testId);
		List<String> closedResources = new ArrayList<>();
		UiJourneyEnvironment environment = environmentWith(
				() -> { throw new IllegalStateException("Compose did not start"); },
				() -> closedResources.add("web driver"), () -> closedResources.add("compose"),
				new UiJourneyEnvironment.BrowserEvidence() {
					@Override
					public boolean hasStarted() {
						throw new IllegalStateException("WebDriver state is unavailable");
					}

					@Override
					public byte[] screenshot() {
						throw new AssertionError("The browser state must be checked first");
					}

					@Override
					public String pageSource() {
						throw new AssertionError("The browser state must be checked first");
					}

					@Override
					public String consoleLog() {
						throw new AssertionError("The browser state must be checked first");
					}
				}, service -> null);

		delete(artifactDirectory);
		try {
			assertThatThrownBy(() -> environment.beforeAll(context(testId)))
					.isInstanceOf(IllegalStateException.class)
					.hasMessage("Compose did not start");

			assertThat(artifactDirectory).isDirectory();
			assertThat(artifactNames(artifactDirectory)).isEmpty();
			assertThat(closedResources).containsExactly("web driver", "compose");
		}
		finally {
			delete(artifactDirectory);
		}
	}

	@Test
	void continuesCleanupWhenServiceLogCollectionFails() throws Exception {
		String testId = "failed-service-log-collection";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", testId);
		List<String> closedResources = new ArrayList<>();
		UiJourneyEnvironment environment = environmentWith(
				() -> { throw new IllegalStateException("Compose did not start"); },
				() -> closedResources.add("web driver"), () -> closedResources.add("compose"),
				noBrowserEvidence(), service -> { throw new IllegalStateException("Cannot collect " + service + " logs"); });

		delete(artifactDirectory);
		try {
			assertThatThrownBy(() -> environment.beforeAll(context(testId)))
					.isInstanceOf(IllegalStateException.class)
					.hasMessage("Compose did not start");

			assertThat(artifactDirectory).isDirectory();
			assertThat(artifactNames(artifactDirectory)).isEmpty();
			assertThat(closedResources).containsExactly("web driver", "compose");
		}
		finally {
			delete(artifactDirectory);
		}
	}

	@Test
	void redactsOidcClientSecretsFromCapturedServiceLogs() throws Exception {
		String testId = "redacted-service-logs";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", testId);
		UiJourneyEnvironment environment = environmentWith(
				() -> { throw new IllegalStateException("Compose did not start"); }, () -> {}, () -> {},
				noBrowserEvidence(), service -> service.equals("app")
						? "OIDC_CLIENT_SECRET=must-not-appear-in-artifacts" : null);

		delete(artifactDirectory);
		try {
			assertThatThrownBy(() -> environment.beforeAll(context(testId)))
					.isInstanceOf(IllegalStateException.class)
					.hasMessage("Compose did not start");

			assertThat(java.nio.file.Files.readString(artifactDirectory.resolve("app.log")))
					.contains("OIDC_CLIENT_SECRET=[REDACTED]")
					.doesNotContain("must-not-appear-in-artifacts");
		}
		finally {
			delete(artifactDirectory);
		}
	}

	@Test
	void capturesArtifactsAndCleansUpWhenStartupFails() throws Exception {
		String testId = "failed-compose-startup";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", testId);
		List<String> closedResources = new ArrayList<>();
		UiJourneyEnvironment environment = new UiJourneyEnvironment(
				() -> { throw new IllegalStateException("Compose did not start"); },
				() -> closedResources.add("web driver"), () -> closedResources.add("compose"));

		delete(artifactDirectory);
		try {
			assertThatThrownBy(() -> environment.beforeAll(context(testId)))
					.isInstanceOf(IllegalStateException.class)
					.hasMessage("Compose did not start");

			assertThat(artifactDirectory).isDirectory();
			assertThat(closedResources).containsExactly("web driver", "compose");
		}
		finally {
			delete(artifactDirectory);
		}
	}

	private ExtensionContext context(String uniqueId) {
		return (ExtensionContext) Proxy.newProxyInstance(
				getClass().getClassLoader(),
				new Class<?>[] { ExtensionContext.class },
				(proxy, method, arguments) -> switch (method.getName()) {
					case "getUniqueId" -> uniqueId;
					case "toString" -> uniqueId;
					default -> defaultValue(method.getReturnType());
				});
	}

	private UiJourneyEnvironment environmentWith(Runnable startCompose, Runnable closeDriver, Runnable stopCompose,
			UiJourneyEnvironment.BrowserEvidence browserEvidence, Function<String, String> serviceLogs) {
		return new UiJourneyEnvironment(startCompose, closeDriver, stopCompose, browserEvidence, serviceLogs);
	}

	private UiJourneyEnvironment.BrowserEvidence noBrowserEvidence() {
		return new UiJourneyEnvironment.BrowserEvidence() {
			@Override
			public boolean hasStarted() {
				return false;
			}

			@Override
			public byte[] screenshot() {
				throw new AssertionError("No browser is available");
			}

			@Override
			public String pageSource() {
				throw new AssertionError("No browser is available");
			}

			@Override
			public String consoleLog() {
				throw new AssertionError("No browser is available");
			}
		};
	}

	private List<String> artifactNames(Path artifactDirectory) throws Exception {
		try (var artifacts = java.nio.file.Files.list(artifactDirectory)) {
			return artifacts.map(path -> path.getFileName().toString()).toList();
		}
	}

	private Object defaultValue(Class<?> returnType) {
		if (returnType == boolean.class) return false;
		if (returnType == byte.class) return (byte) 0;
		if (returnType == short.class) return (short) 0;
		if (returnType == int.class) return 0;
		if (returnType == long.class) return 0L;
		if (returnType == float.class) return 0F;
		if (returnType == double.class) return 0D;
		if (returnType == char.class) return '\0';
		return null;
	}

	private void delete(Path path) throws Exception {
		if (!java.nio.file.Files.exists(path)) return;
		try (var paths = java.nio.file.Files.walk(path)) {
			paths.sorted(Comparator.reverseOrder()).forEach(candidate -> {
				try {
					java.nio.file.Files.delete(candidate);
				}
				catch (java.io.IOException exception) {
					throw new IllegalStateException(exception);
				}
			});
		}
	}
}
