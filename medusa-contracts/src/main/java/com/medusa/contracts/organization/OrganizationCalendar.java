package com.medusa.contracts.organization;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Business dates of an organization. A module uses it for dates that mean "today" where the
 * organization works, such as the posting date of a stock transaction.
 */
public interface OrganizationCalendar {

    /** @throws IllegalArgumentException if there is no such organization */
    ZoneId timeZone(UUID organizationId);

    /** The current date in the organization's time zone. */
    LocalDate today(UUID organizationId);
}
