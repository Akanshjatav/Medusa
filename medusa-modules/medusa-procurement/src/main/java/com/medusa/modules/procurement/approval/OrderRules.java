package com.medusa.modules.procurement.approval;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.contracts.security.Directory;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.rules.api.BusinessRules;
import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.api.RuleFact;
import com.medusa.modules.rules.api.RuleFactType;
import com.medusa.modules.rules.api.RuleOutcome;
import com.medusa.modules.rules.api.RulePoint;
import com.medusa.modules.rules.api.RulePoints;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The points where procurement checks business rules (decision 53). Rules come on top of the
 * order's own checks and the approval policies, which apply whatever the rules say; without the
 * rules module nothing here applies.
 */
@Component
public class OrderRules implements RulePoints {

    public static final String SUBMIT = "procurement.purchase-order.submit";
    public static final String APPROVE = "procurement.purchase-order.approve";

    private static final List<RuleFact> FACTS = List.of(
            new RuleFact("total", "Order total", RuleFactType.NUMBER),
            new RuleFact("currency", "Currency", RuleFactType.TEXT),
            new RuleFact("lines", "Number of lines", RuleFactType.NUMBER),
            new RuleFact("expectedOn", "Expected on", RuleFactType.DATE),
            new RuleFact("fromRequisition", "Made from a requisition", RuleFactType.BOOLEAN));

    private final ObjectProvider<BusinessRules> rules;
    private final Directory directory;

    OrderRules(ObjectProvider<BusinessRules> rules, Directory directory) {
        this.rules = rules;
        this.directory = directory;
    }

    @Override
    public List<RulePoint> rulePoints() {
        return List.of(
                new RulePoint(SUBMIT, ProcurementModule.ID, "Submitting a purchase order", FACTS,
                        EnumSet.of(RuleActionType.REFUSE)),
                new RulePoint(APPROVE, ProcurementModule.ID, "Approving a purchase order", FACTS,
                        EnumSet.of(RuleActionType.REFUSE, RuleActionType.REQUIRE_ROLE)));
    }

    /** Refuses submitting the order when a rule says so. */
    public void checkSubmit(UUID organizationId, Map<String, Object> facts) {
        check(organizationId, SUBMIT, facts).refusal().ifPresent(match -> {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, match.message());
        });
    }

    /** Refuses approving the order when a rule says so, or when the approver lacks a role a rule asks for. */
    public void checkApprove(AuthenticatedUser approver, Map<String, Object> facts) {
        RuleOutcome outcome = check(approver.organizationId(), APPROVE, facts);
        outcome.refusal().ifPresent(match -> {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, match.message());
        });
        Set<String> required = outcome.requiredRoles();
        if (!required.isEmpty()) {
            Set<String> held = directory.roleCodes(approver.id());
            List<String> missing = outcome.matches().stream()
                    .filter(match -> match.role() != null && !held.contains(match.role()))
                    .map(match -> match.message()).distinct().toList();
            if (!missing.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, String.join(" ", missing)
                        + " (needs the role " + required.stream().filter(role -> !held.contains(role))
                                .collect(Collectors.joining(", ")) + ")");
            }
        }
    }

    private RuleOutcome check(UUID organizationId, String point, Map<String, Object> facts) {
        BusinessRules available = rules.getIfAvailable();
        return available == null ? RuleOutcome.NONE : available.check(organizationId, point, facts);
    }
}
