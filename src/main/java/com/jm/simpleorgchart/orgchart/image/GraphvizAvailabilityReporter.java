package com.jm.simpleorgchart.orgchart.image;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public final class GraphvizAvailabilityReporter {
	private static final Logger log = LoggerFactory.getLogger(GraphvizAvailabilityReporter.class);
	private final GraphvizRenderer renderer;

	public GraphvizAvailabilityReporter(GraphvizRenderer renderer) { this.renderer = renderer; }

	@EventListener(ApplicationReadyEvent.class)
	public void reportAvailability() {
		try {
			log.info("Graphviz renderer available: {}", renderer.version());
		} catch (OrgChartRenderException exception) {
			log.warn("Graphviz renderer unavailable: {}", exception.reason());
		}
	}
}
