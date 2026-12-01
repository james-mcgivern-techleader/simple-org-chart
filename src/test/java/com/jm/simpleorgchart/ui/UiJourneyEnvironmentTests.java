package com.jm.simpleorgchart.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
	void createsATestSpecificArtifactDirectoryWhenATestFails() throws Exception {
		String testId = "failed-browser-journey";
		Path artifactDirectory = Path.of("target", "ui-journey-artifacts", testId);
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
