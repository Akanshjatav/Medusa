package com.medusa.application;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Finds JPA entities and repositories in core and in installed modules. */
@Configuration(proxyBeanMethods = false)
@EntityScan({"com.medusa.core", "com.medusa.modules"})
@EnableJpaRepositories({"com.medusa.core", "com.medusa.modules"})
class PersistenceConfiguration {
}
