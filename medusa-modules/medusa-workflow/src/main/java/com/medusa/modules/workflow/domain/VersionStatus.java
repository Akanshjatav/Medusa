package com.medusa.modules.workflow.domain;

public enum VersionStatus {
    /** Can still change. At most one per flow. */
    DRAFT,
    /** The version new approvals start on. Never changes. At most one per flow. */
    PUBLISHED,
    /** Was published; approvals that started on it carry on with it. */
    RETIRED
}
