package com.medusa.modules.inventory.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.domain.NewStockDocument;
import com.medusa.modules.inventory.domain.NewStockLine;
import com.medusa.modules.inventory.domain.ReverseStockLine;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.dto.ReverseStockRequest;
import com.medusa.modules.inventory.dto.StockAdjustmentRequest;
import com.medusa.modules.inventory.dto.StockDocumentResponse;
import com.medusa.modules.inventory.dto.StockMoveRequest;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.repository.StockDocumentRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The stock commands of the API: permission, idempotency, then {@link StockPostingService}, all in
 * one transaction (decision 29). Repeating a command with the same key returns its document and
 * changes nothing. A refused command is rolled back with its key, so it may be tried again.
 */
@Service
@Transactional
public class StockCommandService {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");

    private final StockPostingService posting;
    private final StockCommandLog log;
    private final StockDocumentRepository documents;
    private final StockViews views;

    StockCommandService(
            StockPostingService posting, StockCommandLog log, StockDocumentRepository documents, StockViews views) {
        this.posting = posting;
        this.log = log;
        this.documents = documents;
        this.views = views;
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.STOCK_RECEIVE + "')")
    public StockDocumentResponse receive(AuthenticatedUser caller, String key, StockMoveRequest request) {
        return create(caller, key, moved(StockDocumentType.RECEIPT, request), request.asDraft());
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.STOCK_ISSUE + "')")
    public StockDocumentResponse issue(AuthenticatedUser caller, String key, StockMoveRequest request) {
        return create(caller, key, moved(StockDocumentType.ISSUE, request), request.asDraft());
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.STOCK_ADJUST + "')")
    public StockDocumentResponse adjust(AuthenticatedUser caller, String key, StockAdjustmentRequest request) {
        List<NewStockLine> lines = request.lines().stream()
                .map(line -> new NewStockLine(line.productId(), line.unitId(), line.quantity(), line.direction()))
                .toList();
        return create(caller, key, new NewStockDocument(StockDocumentType.ADJUSTMENT, request.warehouseId(),
                Texts.optional(request.reference()), Texts.optional(request.note()), lines), request.asDraft());
    }

    /** Needs the permission for the document's type. */
    public StockDocumentResponse post(AuthenticatedUser caller, String key, UUID documentId) {
        requirePermissionFor(caller, documentId);
        return once(caller, key, hash("post", documentId), () -> posting.post(caller, documentId));
    }

    /** Needs the permission for the document's type. */
    public StockDocumentResponse cancel(AuthenticatedUser caller, String key, UUID documentId) {
        requirePermissionFor(caller, documentId);
        return once(caller, key, hash("cancel", documentId), () -> posting.cancel(caller, documentId));
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.STOCK_REVERSE + "')")
    public StockDocumentResponse reverse(
            AuthenticatedUser caller, String key, UUID documentId, ReverseStockRequest request) {
        String note = Texts.optional(request.note());
        List<Object> parts = new ArrayList<>();
        parts.add("reverse");
        parts.add(documentId);
        parts.add(note);
        List<ReverseStockLine> lines = null;
        if (request.lines() != null) {
            lines = request.lines().stream()
                    .map(line -> new ReverseStockLine(line.lineNumber(), line.quantity())).toList();
            for (ReverseStockLine line : lines) {
                parts.add(line.lineNumber());
                parts.add(line.quantity().stripTrailingZeros().toPlainString());
            }
        }
        List<ReverseStockLine> chosen = lines;
        return once(caller, key, hash(parts.toArray()), () -> posting.reverse(caller, documentId, note, chosen));
    }

    private static NewStockDocument moved(StockDocumentType type, StockMoveRequest request) {
        List<NewStockLine> lines = request.lines().stream()
                .map(line -> new NewStockLine(line.productId(), line.unitId(), line.quantity(), null))
                .toList();
        return new NewStockDocument(type, request.warehouseId(), Texts.optional(request.reference()),
                Texts.optional(request.note()), lines);
    }

    private StockDocumentResponse create(AuthenticatedUser caller, String key, NewStockDocument request, boolean draft) {
        return once(caller, key, hash(request, draft), () -> {
            StockDocument document = posting.createDraft(caller, request);
            return draft ? document : posting.post(caller, document.getId());
        });
    }

    private StockDocumentResponse once(
            AuthenticatedUser caller, String key, String requestHash, Supplier<StockDocument> command) {
        // Checked here and not by an annotation on the header, which would turn off the per-field
        // errors of the request body.
        if (!KEY.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The Idempotency-Key must be 8 to 100 letters, digits, dots, colons, dashes or underscores.");
        }
        Optional<UUID> earlier = log.claim(caller, key, requestHash);
        UUID document = earlier.orElseGet(() -> {
            UUID created = command.get().getId();
            log.complete(caller, key, created);
            return created;
        });
        return views.document(caller.organizationId(), document);
    }

    private void requirePermissionFor(AuthenticatedUser caller, UUID documentId) {
        Optional<StockDocumentType> type = documents.findType(documentId, caller.organizationId());
        if (type.isEmpty()) {
            // Only someone who may change some stock learns whether a document exists.
            if (!has(InventoryModule.STOCK_RECEIVE) && !has(InventoryModule.STOCK_ISSUE)
                    && !has(InventoryModule.STOCK_ADJUST)) {
                throw new AccessDeniedException("No stock permission");
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such stock document.");
        }
        String permission = switch (type.get()) {
            case RECEIPT -> InventoryModule.STOCK_RECEIVE;
            case ISSUE -> InventoryModule.STOCK_ISSUE;
            case ADJUSTMENT -> InventoryModule.STOCK_ADJUST;
            case REVERSAL -> InventoryModule.STOCK_REVERSE;
        };
        if (!has(permission)) {
            throw new AccessDeniedException("Needs " + permission);
        }
    }

    private static boolean has(String permission) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> permission.equals(authority.getAuthority()));
    }

    private static String hash(NewStockDocument request, boolean draft) {
        Object[] parts = new Object[5 + 4 * request.lines().size()];
        int i = 0;
        parts[i++] = request.type();
        parts[i++] = request.warehouseId();
        parts[i++] = request.reference();
        parts[i++] = request.note();
        parts[i++] = draft;
        for (NewStockLine line : request.lines()) {
            parts[i++] = line.productId();
            parts[i++] = line.unitId();
            // 5 and 5.00 are the same quantity.
            parts[i++] = line.quantity().stripTrailingZeros().toPlainString();
            parts[i++] = line.direction();
        }
        return hash(parts);
    }

    /** Each part is written with its length, so different contents never read the same. */
    private static String hash(Object... parts) {
        StringBuilder content = new StringBuilder();
        for (Object part : parts) {
            String text = part == null ? "" : part.toString();
            content.append(part == null ? -1 : text.length()).append(':').append(text);
        }
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
