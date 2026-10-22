package com.jm.simpleorgchart;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import com.jm.simpleorgchart.devdata.DevDataSeeder;

@SpringBootTest
class SimpleOrgChartApplicationTests extends PostgresIntegrationTest {

	@Autowired
	private ApplicationContext applicationContext;

	@Test
	void contextLoads() {
	}

	@Test
	void doesNotLoadDevelopmentSeederByDefault() {
		assertThat(applicationContext.getBeansOfType(DevDataSeeder.class)).isEmpty();
	}

}
