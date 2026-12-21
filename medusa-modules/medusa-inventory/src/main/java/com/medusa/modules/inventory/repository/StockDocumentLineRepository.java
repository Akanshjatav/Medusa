package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.StockDocumentLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Lines are reached only through a document the caller has already found in its organization. */
public interface StockDocumentLineRepository extends Repository<StockDocumentLine, UUID> {

    StockDocumentLine save(StockDocumentLine line);

    void flush();

    List<StockDocumentLine> findByDocumentIdOrderByLineNumber(UUID documentId);
}
