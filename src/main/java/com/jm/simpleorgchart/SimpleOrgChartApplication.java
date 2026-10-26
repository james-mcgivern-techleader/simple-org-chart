package com.jm.simpleorgchart;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class SimpleOrgChartApplication {

	public static void main(String[] args) {
		SpringApplication.run(SimpleOrgChartApplication.class, args);
	}

	@Bean
	Clock applicationClock() {
		return Clock.systemUTC();
	}

}
