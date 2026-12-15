package com.medusa.core.modules.repository;

import com.medusa.core.modules.entity.ActivationStatus;
import com.medusa.core.modules.entity.RegisteredModule;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RegisteredModuleRepository extends JpaRepository<RegisteredModule, UUID> {

    List<RegisteredModule> findAllByOrderByModuleId();

    boolean existsByModuleIdAndActivationStatus(String moduleId, ActivationStatus activationStatus);

    /**
     * All modules, held until the transaction ends. Lifecycle changes depend on the state of other
     * modules, so competing changes must wait for each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from RegisteredModule m order by m.moduleId")
    List<RegisteredModule> lockAll();
}
