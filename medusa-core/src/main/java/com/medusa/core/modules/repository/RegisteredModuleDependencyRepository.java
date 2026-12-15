package com.medusa.core.modules.repository;

import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.modules.entity.RegisteredModuleDependency;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RegisteredModuleDependencyRepository extends JpaRepository<RegisteredModuleDependency, UUID> {

    List<RegisteredModuleDependency> findByModule(RegisteredModule module);

    @Query("select d from RegisteredModuleDependency d join fetch d.module order by d.dependsOnModuleId")
    List<RegisteredModuleDependency> findAllWithModules();
}
