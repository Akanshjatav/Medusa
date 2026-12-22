package com.medusa.modules.sales.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.dto.AddressRequest;
import com.medusa.modules.sales.dto.ContactRequest;
import com.medusa.modules.sales.dto.CreateCustomerRequest;
import com.medusa.modules.sales.dto.CustomerListItem;
import com.medusa.modules.sales.dto.CustomerResponse;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.dto.UpdateCustomerRequest;
import com.medusa.modules.sales.entity.Customer;
import com.medusa.modules.sales.entity.CustomerAddress;
import com.medusa.modules.sales.entity.CustomerContact;
import com.medusa.modules.sales.entity.CustomerDetails;
import com.medusa.modules.sales.repository.CustomerRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Works only with the customers of the caller's own organization. Every change locks the customer
 * and is audited.
 */
@Service
public class CustomerService {

    private final CustomerRepository customers;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerService(CustomerRepository customers, AuditRecorder audit, Clock clock) {
        this.customers = customers;
        this.audit = audit;
        this.clock = clock;
    }

    /** Searches code, name and email. @param active null for all */
    @PreAuthorize("hasAuthority('" + SalesModule.CUSTOMER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<CustomerListItem> list(AuthenticatedUser caller, int page, int size, String search,
            Boolean active, Sort sort) {
        return PageResponse.from(customers.search(caller.organizationId(), active, Texts.containing(search),
                PageRequest.of(page, size, sort)), CustomerListItem::from);
    }

    /** A customer of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + SalesModule.CUSTOMER_READ + "')")
    @Transactional(readOnly = true)
    public CustomerResponse get(AuthenticatedUser caller, UUID id) {
        return CustomerResponse.from(customers.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(CustomerService::notFound));
    }

    @PreAuthorize("hasAuthority('" + SalesModule.CUSTOMER_MANAGE + "')")
    @Transactional
    public CustomerResponse create(AuthenticatedUser caller, CreateCustomerRequest request) {
        String code = Texts.code(request.code());
        if (customers.existsByOrganizationIdAndCode(caller.organizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another customer already has this code.");
        }
        Customer customer = new Customer(caller.organizationId(), caller.id(), code);
        apply(customer, request.details());
        customer = customers.saveAndFlush(customer);
        audit.record(caller, "sales.customer.created", target(customer), "code " + code);
        return CustomerResponse.from(customer);
    }

    @PreAuthorize("hasAuthority('" + SalesModule.CUSTOMER_MANAGE + "')")
    @Transactional
    public CustomerResponse update(AuthenticatedUser caller, UUID id, UpdateCustomerRequest request) {
        Customer customer = lock(caller, id);
        apply(customer, request);
        customer = customers.saveAndFlush(customer);
        audit.record(caller, "sales.customer.updated", target(customer), null);
        return CustomerResponse.from(customer);
    }

    /** Changing to the state it already has does nothing and records nothing. */
    @PreAuthorize("hasAuthority('" + SalesModule.CUSTOMER_MANAGE + "')")
    @Transactional
    public CustomerResponse setActive(AuthenticatedUser caller, UUID id, boolean active) {
        Customer customer = lock(caller, id);
        if (customer.isActive() != active) {
            customer.setActive(active);
            customer.touch(now());
            customer = customers.saveAndFlush(customer);
            audit.record(caller, active ? "sales.customer.activated" : "sales.customer.deactivated",
                    target(customer), null);
        }
        return CustomerResponse.from(customer);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private Customer lock(AuthenticatedUser caller, UUID id) {
        return customers.lockByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(CustomerService::notFound);
    }

    private void apply(Customer customer, UpdateCustomerRequest request) {
        customer.touch(now());
        customer.describe(new CustomerDetails(request.name().strip(), email(request.email()),
                Texts.optional(request.phone()), Texts.optional(request.billingAddress()),
                Texts.optional(request.taxNumber()), request.paymentTermsDays(), Texts.optional(request.notes())));
        applyContacts(customer, request.contactsOrEmpty());
        applyAddresses(customer, request.addressesOrEmpty());
    }

    private void applyContacts(Customer customer, List<ContactRequest> wanted) {
        if (wanted.stream().filter(ContactRequest::isPrimary).count() > 1) {
            throw unusable("Only one contact can be the primary contact.");
        }
        Map<UUID, CustomerContact> existing = byId(customer.contacts(), CustomerContact::getId);
        requireKnown(wanted.stream().map(ContactRequest::id).toList(), existing.keySet(), "contact");
        customer.contacts().clear();
        int position = 0;
        for (ContactRequest request : wanted) {
            CustomerContact contact = request.id() == null
                    ? new CustomerContact(customer.getOrganizationId())
                    : existing.get(request.id());
            contact.describe(++position, request.name().strip(), Texts.optional(request.role()),
                    email(request.email()), Texts.optional(request.phone()), request.isPrimary());
            customer.contacts().add(contact);
        }
    }

    /** With addresses there is always one default: the first one, unless another is chosen. */
    private void applyAddresses(Customer customer, List<AddressRequest> wanted) {
        long defaults = wanted.stream().filter(AddressRequest::isDefault).count();
        if (defaults > 1) {
            throw unusable("Only one delivery address can be the default.");
        }
        Map<UUID, CustomerAddress> existing = byId(customer.addresses(), CustomerAddress::getId);
        requireKnown(wanted.stream().map(AddressRequest::id).toList(), existing.keySet(), "delivery address");
        customer.addresses().clear();
        int position = 0;
        for (AddressRequest request : wanted) {
            CustomerAddress address = request.id() == null
                    ? new CustomerAddress(customer.getOrganizationId())
                    : existing.get(request.id());
            position++;
            address.describe(position, request.label().strip(), request.line1().strip(),
                    Texts.optional(request.line2()), request.city().strip(), Texts.optional(request.region()),
                    Texts.optional(request.postalCode()), request.country().strip().toUpperCase(Locale.ROOT),
                    request.isDefault() || (defaults == 0 && position == 1));
            customer.addresses().add(address);
        }
    }

    private static <T> Map<UUID, T> byId(List<T> items, Function<T, UUID> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    /** Each ID once, and only IDs of this customer's own entries. */
    private static void requireKnown(List<UUID> ids, Set<UUID> known, String what) {
        Set<UUID> seen = new HashSet<>();
        for (UUID id : ids) {
            if (id == null) {
                continue;
            }
            if (!known.contains(id)) {
                throw unusable("The customer has no such " + what + ".");
            }
            if (!seen.add(id)) {
                throw unusable("A " + what + " is named twice.");
            }
        }
    }

    private static String email(String email) {
        String cleaned = Texts.optional(email);
        return cleaned == null ? null : cleaned.toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such customer.");
    }

    private static ResponseStatusException unusable(String detail) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }

    private static String target(Customer customer) {
        return "sales-customer:" + customer.getId();
    }
}
