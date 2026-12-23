package com.medusa.modules.inventory.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ReceivedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockCommandRefusedException.Reason;
import com.medusa.modules.inventory.api.StockReceipt;
import com.medusa.modules.inventory.api.StockReceiving;
import com.medusa.modules.inventory.domain.NewStockDocument;
import com.medusa.modules.inventory.domain.NewStockLine;
import com.medusa.modules.inventory.domain.QuantityNotAllowedException;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.repository.StockDocumentRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stock receipts that other modules post as part of their own operations (decision 35). The same
 * idempotency log as the API's commands makes each key post once.
 */
@Service
public class StockReceivingService implements StockReceiving {

    private final StockPostingService posting;
    private final StockCommandLog log;
    private final StockDocumentRepository documents;

    StockReceivingService(StockPostingService posting, StockCommandLog log, StockDocumentRepository documents) {
        this.posting = posting;
        this.log = log;
        this.documents = documents;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ReceivedStock receive(AuthenticatedUser caller, StockReceipt receipt) {
        if (receipt.key() == null || !StockCommandService.KEY.matcher(receipt.key()).matches()) {
            throw new IllegalArgumentException("Not a valid stock command key: " + receipt.key());
        }
        List<NewStockLine> lines = receipt.lines().stream()
                .map(line -> new NewStockLine(line.productId(), line.unitId(), line.quantity(), null))
                .toList();
        NewStockDocument request = new NewStockDocument(StockDocumentType.RECEIPT, receipt.warehouseId(),
                Texts.optional(receipt.reference()), Texts.optional(receipt.note()), lines);
        try {
            Optional<UUID> earlier = log.claim(caller, receipt.key(), StockCommandService.hash(request, false));
            UUID id = earlier.orElseGet(() -> {
                StockDocument draft = posting.createDraft(caller, request, true);
                UUID posted = posting.post(caller, draft.getId()).getId();
                log.complete(caller, receipt.key(), posted);
                return posted;
            });
            StockDocument document = documents.findByIdAndOrganizationId(id, caller.organizationId()).orElseThrow();
            return new ReceivedStock(document.getId(), document.getPostingDate());
        } catch (QuantityNotAllowedException exception) {
            throw new StockCommandRefusedException(Reason.NOT_ALLOWED, exception.getMessage());
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                throw new StockCommandRefusedException(Reason.KEY_REUSED, exception.getReason());
            }
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.UNPROCESSABLE_CONTENT)) {
                throw new StockCommandRefusedException(Reason.NOT_ALLOWED, exception.getReason());
            }
            throw exception;
        }
    }
}
