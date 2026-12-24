package com.medusa.testmodules;

import com.medusa.contracts.events.EventReceiver;
import com.medusa.contracts.events.ReceivedEvent;
import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import com.medusa.modules.workflow.api.ApprovalOutcome;
import com.medusa.modules.workflow.api.ApprovalOutcomes;
import com.medusa.modules.workflow.api.FactDefinition;
import com.medusa.modules.workflow.api.FactType;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.api.WorkflowSubjects;
import com.medusa.core.audit.service.AuditService;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Modules that exist only in tests. This package is outside the application's component scan, so a
 * test adds them by passing one of these configurations to the application.
 */
public final class TestModules {

    private TestModules() {
    }

    /** Version 2 of orders, without the catalog it needs. */
    @ModuleResources("test-orders")
    @Configuration(proxyBeanMethods = false)
    public static class OrdersWithoutCatalog {

        @Bean
        PlatformModule orders() {
            return new Orders("2.0.0");
        }
    }

    @ModuleResources("test-catalog")
    @Configuration(proxyBeanMethods = false)
    public static class Catalog {

        @Bean
        PlatformModule catalog() {
            return new PlatformModule() {
                @Override
                public ModuleDescriptor descriptor() {
                    return describe("test-catalog", "1.0.0");
                }

                @Override
                public List<PermissionDefinition> permissions() {
                    return List.of(new PermissionDefinition("catalog.item.read", "View catalog items"));
                }
            };
        }
    }

    /** Catalog with a receiver of test events, which fails while it has failures left. */
    @ModuleResources("test-catalog")
    @Configuration(proxyBeanMethods = false)
    @Import(Catalog.class)
    public static class CatalogWithReceiver {

        public static final String TYPE = "test.thing.happened";

        /** How many more deliveries fail. */
        public static final AtomicInteger FAILURES = new AtomicInteger();

        /** Each event ID once for every delivery that succeeded. */
        public static final List<UUID> RECEIVED = new CopyOnWriteArrayList<>();

        public record Thing(String name) {
        }

        @Bean
        EventReceiver<Thing> thingReceiver(AuditService audit) {
            return new EventReceiver<>() {
                @Override
                public String moduleId() {
                    return "test-catalog";
                }

                @Override
                public String name() {
                    return "count-things";
                }

                @Override
                public String type() {
                    return TYPE;
                }

                @Override
                public Class<Thing> payloadType() {
                    return Thing.class;
                }

                @Override
                public void receive(ReceivedEvent<Thing> event) {
                    // Database work that must happen once, however often delivery is tried.
                    audit.record("test.thing.received", null, event.organizationId(),
                            "thing:" + event.payload().name(), "attempt " + event.attempt());
                    if (FAILURES.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
                        throw new IllegalStateException("The receiver is down");
                    }
                    RECEIVED.add(event.id());
                }
            };
        }
    }

    /** Catalog, orders (which needs catalog), and a module that needs one that is not installed. */
    @ModuleResources({"test-catalog", "test-orders", "test-incomplete"})
    @Configuration(proxyBeanMethods = false)
    @Import(Catalog.class)
    public static class All {

        @Bean
        PlatformModule orders() {
            return new Orders("1.0.0");
        }

        @Bean
        PlatformModule incomplete() {
            return new PlatformModule() {
                @Override
                public ModuleDescriptor descriptor() {
                    return describe("test-incomplete", "1.0.0");
                }

                @Override
                public List<ModuleDependency> dependencies() {
                    return List.of(new ModuleDependency("test-absent"));
                }
            };
        }
    }

    /** Its descriptor leaves out the dependency that the module declares. */
    @ModuleResources("test-orders-mismatched")
    @Configuration(proxyBeanMethods = false)
    public static class MismatchedOrders {

        @Bean
        PlatformModule orders() {
            return new Orders("1.0.0");
        }
    }

    /** Orders needs a catalog newer than the one installed, so the application must not start. */
    @ModuleResources({"test-catalog", "test-orders"})
    @Configuration(proxyBeanMethods = false)
    @Import(Catalog.class)
    public static class OrdersNeedingNewerCatalog {

        @Bean
        PlatformModule orders() {
            return new Orders("1.0.0", "1.1.0");
        }
    }

    private record Orders(String version, String catalogVersion) implements PlatformModule {

        Orders(String version) {
            this(version, "1.0.0");
        }

        @Override
        public ModuleDescriptor descriptor() {
            return describe("test-orders", version);
        }

        @Override
        public List<ModuleDependency> dependencies() {
            return List.of(new ModuleDependency("test-catalog", catalogVersion));
        }
    }

    private static ModuleDescriptor describe(String id, String version) {
        return new ModuleDescriptor(id, id, "A module for tests", version, PlatformContract.VERSION);
    }

    /** Lets the sample module's records be approved, as a module would by naming them. */
    @Configuration(proxyBeanMethods = false)
    public static class ApprovableRecords {

        public static final String SUBJECT = "sample.record";

        /** What approvals told the sample module, in order. */
        public static final List<ApprovalOutcome> OUTCOMES = new CopyOnWriteArrayList<>();

        /** When set, the sample module refuses every outcome, as a module whose record cannot change. */
        public static volatile boolean refuse;

        @Bean
        ApprovalOutcomes sampleOutcomes() {
            return new ApprovalOutcomes() {
                @Override
                public String subjectType() {
                    return SUBJECT;
                }

                @Override
                public void approved(ApprovalOutcome outcome) {
                    seen(outcome);
                }

                @Override
                public void rejected(ApprovalOutcome outcome) {
                    seen(outcome);
                }

                private void seen(ApprovalOutcome outcome) {
                    if (refuse) {
                        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The record cannot change now.");
                    }
                    OUTCOMES.add(outcome);
                }
            };
        }

        @Bean
        WorkflowSubjects sampleRecords() {
            return () -> List.of(new WorkflowSubject(SUBJECT, "medusa-sample", "Sample records", List.of(
                    new FactDefinition("amount", "Amount", FactType.NUMBER),
                    new FactDefinition("category", "Category", FactType.TEXT),
                    new FactDefinition("urgent", "Urgent", FactType.BOOLEAN),
                    new FactDefinition("neededBy", "Needed by", FactType.DATE))));
        }
    }
}
