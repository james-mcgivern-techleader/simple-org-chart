package com.jm.simpleorgchart;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import com.jm.simpleorgchart.devdata.DevDataSeeder;

@SpringBootTest(properties = "app.dev-data.enabled=true")
class DevDataPropertyWithoutProfileApplicationTests extends PostgresIntegrationTest {

	@Autowired
	private ApplicationContext applicationContext;

	@Test
	void doesNotLoadDevelopmentSeederWithoutDevProfile() {
		assertThat(applicationContext.getBeansOfType(DevDataSeeder.class)).isEmpty();
	}
}
