package com.jm.simpleorgchart.orgchart.image;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OrgChartImageProperties.class)
public class OrgChartImageConfiguration {
}
