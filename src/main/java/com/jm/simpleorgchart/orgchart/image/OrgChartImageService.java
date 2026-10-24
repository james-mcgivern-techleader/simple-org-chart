package com.jm.simpleorgchart.orgchart.image;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.orgchart.OrgChartService;

@Service
public final class OrgChartImageService {
	private static final Logger log = LoggerFactory.getLogger(OrgChartImageService.class);
	private final OrgChartService orgChartService;
	private final OrgChartDotBuilder dotBuilder;
	private final GraphvizRenderer renderer;
	private final OrgChartSvgDecorator decorator;

	public OrgChartImageService(OrgChartService orgChartService, OrgChartDotBuilder dotBuilder,
			GraphvizRenderer renderer, OrgChartSvgDecorator decorator) {
		this.orgChartService = orgChartService;
		this.dotBuilder = dotBuilder;
		this.renderer = renderer;
		this.decorator = decorator;
	}

	public byte[] renderSvg() {
		long started = System.nanoTime();
		byte[] dot = dotBuilder.build(orgChartService.getOrgChart()).getBytes(StandardCharsets.UTF_8);
		byte[] svg = decorator.decorate(renderer.render(dot));
		log.info("Org chart image category=COMPLETED elapsedMs={} dotBytes={} svgBytes={}",
				Duration.ofNanos(System.nanoTime() - started).toMillis(), dot.length, svg.length);
		return svg;
	}
}
