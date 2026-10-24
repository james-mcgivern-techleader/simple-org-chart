package com.jm.simpleorgchart.orgchart.image;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.org-chart.image")
public record OrgChartImageProperties(
		@NotBlank @DefaultValue("dot") String executable,
		@NotNull @DurationMin(millis = 1) @DefaultValue("10s") Duration timeout,
		@Positive @DefaultValue("16777216") int maxSvgBytes,
		@Positive @DefaultValue("65536") int maxStderrBytes,
		@Positive @DefaultValue("2") int maxConcurrentRenders,
		@NotNull @DurationMin(millis = 1) @DefaultValue("250ms") Duration terminationGrace) {
}
