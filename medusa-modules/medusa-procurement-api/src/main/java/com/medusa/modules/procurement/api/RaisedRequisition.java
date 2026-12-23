package com.medusa.modules.procurement.api;

import java.util.UUID;

/** A draft requisition made for another module. */
public record RaisedRequisition(UUID id, String number) {
}
