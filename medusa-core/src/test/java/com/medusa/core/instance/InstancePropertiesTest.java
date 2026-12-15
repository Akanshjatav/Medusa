package com.medusa.core.instance;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class InstancePropertiesTest {

    private static final String URL = "medusa.instance.public-base-url=https://acme.medusa.example";

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(TestConfiguration.class);

    @Test
    void bindsValidIdentity() {
        runner.withPropertyValues("medusa.instance.id=acme-test", URL).run(context -> {
            InstanceProperties instance = context.getBean(InstanceProperties.class);
            assertThat(instance.id()).isEqualTo("acme-test");
            assertThat(instance.publicBaseUrl()).isEqualTo(URI.create("https://acme.medusa.example"));
        });
    }

    @Test
    void failsStartupWhenIdIsMissing() {
        runner.withPropertyValues(URL).run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("MEDUSA_INSTANCE_ID"));
    }

    @Test
    void failsStartupWhenPublicBaseUrlIsMissing() {
        runner.withPropertyValues("medusa.instance.id=acme").run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("MEDUSA_PUBLIC_BASE_URL"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Acme", "acme_test", "-acme", "acme-", "acme test"})
    void rejectsIdsThatAreNotSlugs(String id) {
        runner.withPropertyValues("medusa.instance.id=" + id, URL)
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(InstanceProperties.class)
    static class TestConfiguration {
    }
}
