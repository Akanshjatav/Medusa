package com.medusa.core.navigation.service;

import com.medusa.core.modules.service.InstalledModules;
import com.medusa.core.modules.service.ModuleAccessGuard;
import com.medusa.core.navigation.dto.NavigationItemResponse;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NavigationService {

    private final InstalledModules installed;
    private final ModuleAccessGuard access;

    NavigationService(InstalledModules installed, ModuleAccessGuard access) {
        this.installed = installed;
        this.access = access;
    }

    /**
     * Entries of active modules that a user with these permissions may see, ordered by module ID
     * and then as the module declares them.
     */
    @Transactional(readOnly = true)
    public List<NavigationItemResponse> visibleTo(Set<String> permissions) {
        return installed.all().stream()
                .filter(module -> !module.navigation().isEmpty())
                .filter(module -> access.isActive(module.descriptor().id()))
                .flatMap(module -> module.navigation().stream()
                        .filter(entry -> permissions.contains(entry.requiredPermission()))
                        .map(entry -> NavigationItemResponse.from(module.descriptor().name(), entry)))
                .toList();
    }
}
