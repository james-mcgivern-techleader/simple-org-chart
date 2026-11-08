package com.jm.simpleorgchart;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SimpleOrgChartApplication {

	public static void main(String[] args) {
		SpringApplication.run(SimpleOrgChartApplication.class, args);
	}

}
