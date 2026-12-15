package com.medusa.core.configuration.repository;

import com.medusa.core.configuration.entity.ModuleConfiguration;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ModuleConfigurationRepository extends JpaRepository<ModuleConfiguration, UUID> {

    /** The instance-wide values of a module. */
    @Query("select c from ModuleConfiguration c where c.module.moduleId = :moduleId and c.organization is null")
    List<ModuleConfiguration> findForInstance(String moduleId);

    /** The values that one organization set for a module, without the instance-wide ones. */
    @Query("select c from ModuleConfiguration c where c.module.moduleId = :moduleId"
            + " and c.organization.id = :organizationId")
    List<ModuleConfiguration> findForOrganization(String moduleId, UUID organizationId);
}
