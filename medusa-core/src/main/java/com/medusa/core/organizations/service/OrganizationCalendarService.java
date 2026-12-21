package com.medusa.core.organizations.service;

import com.medusa.contracts.organization.OrganizationCalendar;
import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.organizations.repository.OrganizationRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What modules use through {@link OrganizationCalendar}. */
@Service
public class OrganizationCalendarService implements OrganizationCalendar {

    private final OrganizationRepository organizations;
    private final Clock clock;

    OrganizationCalendarService(OrganizationRepository organizations, Clock clock) {
        this.organizations = organizations;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ZoneId timeZone(UUID organizationId) {
        return organizations.findById(organizationId)
                .map(Organization::getTimeZone)
                .orElseThrow(() -> new IllegalArgumentException("No organization " + organizationId));
    }

    @Override
    @Transactional(readOnly = true)
    public LocalDate today(UUID organizationId) {
        return LocalDate.now(clock.withZone(timeZone(organizationId)));
    }
}
