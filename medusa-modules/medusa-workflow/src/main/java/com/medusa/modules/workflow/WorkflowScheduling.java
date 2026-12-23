package com.medusa.modules.workflow;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Runs the check of due times. {@code medusa.workflow.deadlines=false} switches it off. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "medusa.workflow.deadlines", havingValue = "true", matchIfMissing = true)
class WorkflowScheduling {
}
