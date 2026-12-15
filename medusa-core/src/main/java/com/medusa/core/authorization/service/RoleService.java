package com.medusa.core.authorization.service;

import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.authorization.dto.RoleResponse;
import com.medusa.core.authorization.repository.RoleRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoleService {

    private final RoleRepository roles;

    RoleService(RoleRepository roles) {
        this.roles = roles;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_READ + "')")
    @Transactional(readOnly = true)
    public List<RoleResponse> list() {
        return roles.findAll(Sort.by("code")).stream().map(RoleResponse::from).toList();
    }
}
