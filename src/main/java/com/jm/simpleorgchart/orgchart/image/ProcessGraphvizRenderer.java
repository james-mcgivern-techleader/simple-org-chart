package com.jm.simpleorgchart.orgchart.image;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Semaphore;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public final class ProcessGraphvizRenderer implements GraphvizRenderer {
	private static final Logger log = LoggerFactory.getLogger(ProcessGraphvizRenderer.class);
	private final OrgChartImageProperties properties;
	private final GraphvizCommandExecutor executor;
	private final Semaphore permits;

	public ProcessGraphvizRenderer(OrgChartImageProperties properties, GraphvizCommandExecutor executor) {
		this.properties = properties;
		this.executor = executor;
		permits = new Semaphore(properties.maxConcurrentRenders(), true);
	}

	@Override
	public byte[] render(byte[] dot) {
		var result = execute("-Tsvg", dot, properties.maxSvgBytes());
		if (!hasSvgDocumentElement(result.stdout())) throw unavailable();
		return result.stdout();
	}

	@Override
	public String version() {
		var result = execute("-V", new byte[0], properties.maxStderrBytes());
		byte[] version = result.stdout().length > 0 ? result.stdout() : result.stderr();
		if (version.length == 0 || version.length > properties.maxStderrBytes()) throw unavailable();
		try {
			String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(version)).toString();
			var normalized = new StringBuilder();
			text.codePoints().forEach(codePoint -> normalized.appendCodePoint(Character.isISOControl(codePoint) ? ' ' : codePoint));
			String boundedVersion = normalized.toString().strip();
			if (boundedVersion.isEmpty()) throw unavailable();
			return boundedVersion;
		} catch (CharacterCodingException exception) {
			throw unavailable();
		}
	}

	private GraphvizCommandExecutor.Result execute(String argument, byte[] input, int outputLimit) {
		if (!permits.tryAcquire()) {
			log.warn("Graphviz category=BUSY elapsedMs=0 stdoutBytes=0 stderrBytes=0 exitCode=-1");
			throw unavailable();
		}
		long started = System.nanoTime();
		try {
			var request = new GraphvizCommandExecutor.Request(List.of(properties.executable(), argument), input,
					Instant.now().plus(properties.timeout()), outputLimit, properties.maxStderrBytes(), properties.terminationGrace());
			var result = executor.execute(request);
			log.info("Graphviz category={} elapsedMs={} stdoutBytes={} stderrBytes={} exitCode={}",
					result.exitCode() == 0 ? "COMPLETED" : "NONZERO_EXIT", result.elapsed().toMillis(),
					result.stdout().length, result.stderr().length, result.exitCode());
			if (result.exitCode() != 0) throw unavailable();
			return result;
		} catch (GraphvizCommandException exception) {
			log.warn("Graphviz category={} elapsedMs={} stdoutBytes=0 stderrBytes=0 exitCode=-1",
					exception.reason(), Duration.ofNanos(System.nanoTime() - started).toMillis());
			throw new OrgChartRenderException(exception.reason() == GraphvizCommandException.Reason.TIMED_OUT
					? OrgChartRenderException.Reason.TIMEOUT : OrgChartRenderException.Reason.UNAVAILABLE);
		} finally {
			permits.release();
		}
	}

	private boolean hasSvgDocumentElement(byte[] bytes) {
		XMLInputFactory factory = XMLInputFactory.newFactory();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		XMLStreamReader reader = null;
		try {
			reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
			boolean foundDocumentElement = false;
			while (reader.hasNext()) {
				if (reader.next() == XMLStreamConstants.START_ELEMENT && !foundDocumentElement) {
					if (!reader.getLocalName().equals("svg") || !reader.getPrefix().isEmpty()) return false;
					foundDocumentElement = true;
				}
			}
			return foundDocumentElement;
		} catch (XMLStreamException exception) {
			return false;
		} finally {
			if (reader != null) {
				try { reader.close(); } catch (XMLStreamException ignored) { }
			}
		}
	}

	private OrgChartRenderException unavailable() {
		return new OrgChartRenderException(OrgChartRenderException.Reason.UNAVAILABLE);
	}
}
