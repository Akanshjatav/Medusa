package com.medusa.modules.procurement.approval;

/**
 * The answer of an approval policy.
 *
 * @param reason why not, safe to show to the user; null when allowed
 */
public record ApprovalVerdict(boolean allowed, String reason) {

    private static final ApprovalVerdict ALLOWED = new ApprovalVerdict(true, null);

    public static ApprovalVerdict allow() {
        return ALLOWED;
    }

    public static ApprovalVerdict refuse(String reason) {
        return new ApprovalVerdict(false, reason);
    }
}
