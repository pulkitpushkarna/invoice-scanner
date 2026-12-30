package com.invoicescanner;

import com.invoicescanner.security.AccessTokens;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	MongoDBContainer mongoDbContainer() {
		return new MongoDBContainer(DockerImageName.parse("mongo:8.2"));
	}

	@Bean
	DynamicPropertyRegistrar clientSecret() {
		return registry -> registry.add("security.client-secret", () -> AccessTokens.CLIENT_SECRET);
	}

}
