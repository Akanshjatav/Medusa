package com.medusa.testmodules;

import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import com.medusa.contracts.module.RequiresActiveModule;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A test-only module with endpoints and navigation, written the way a real module is. */
@ModuleResources(GuardedModule.ID)
@Configuration(proxyBeanMethods = false)
@Import({GuardedModule.ItemController.class, GuardedModule.ItemService.class})
public class GuardedModule {

    public static final String ID = "test-guarded";

    @Bean
    PlatformModule guarded() {
        return new PlatformModule() {
            @Override
            public ModuleDescriptor descriptor() {
                return new ModuleDescriptor(ID, "Guarded", "A module for tests", "1.0.0", PlatformContract.VERSION);
            }

            @Override
            public List<PermissionDefinition> permissions() {
                return List.of(
                        new PermissionDefinition("guarded.item.read", "View items"),
                        new PermissionDefinition("guarded.item.create", "Create items"));
            }

            @Override
            public List<NavigationDefinition> navigation() {
                return List.of(
                        new NavigationDefinition(ID, "guarded.items", "Items", "guarded.item.read"),
                        new NavigationDefinition(ID, "guarded.new-item", "New item", "guarded.item.create"));
            }
        };
    }

    @RestController
    @RequestMapping("/api/v1/guarded/items")
    @RequiresActiveModule(ID)
    static class ItemController {

        @GetMapping
        @PreAuthorize("hasAuthority('guarded.item.read')")
        public List<String> list() {
            return List.of("item");
        }

        @PostMapping
        @PreAuthorize("hasAuthority('guarded.item.create')")
        public String create() {
            return "created";
        }
    }

    /** Shows that the annotation also protects calls that do not come through a controller. */
    public static class ItemService {

        @RequiresActiveModule(ID)
        public String protectedCall() {
            return "done";
        }

        public String openCall() {
            return "done";
        }
    }
}
