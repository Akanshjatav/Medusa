package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.StockDocumentLine;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Lines are reached only through a document the caller has already found in its organization. */
public interface StockDocumentLineRepository extends Repository<StockDocumentLine, UUID> {

    StockDocumentLine save(StockDocumentLine line);

    void flush();

    List<StockDocumentLine> findByDocumentIdOrderByLineNumber(UUID documentId);

    /** How much of each line of the document is reversed. Lines without a reversal are left out. */
    @Query("""
            select r.reversesLineId as id, sum(r.baseQuantity) as quantity
            from StockDocumentLine r join StockDocumentLine l on l.id = r.reversesLineId
            where l.documentId = :documentId group by r.reversesLineId""")
    List<QuantityById> reversedByLine(@Param("documentId") UUID documentId);

    /** How much of each document is not reversed yet, all lines added up. Zero means nothing is left. */
    @Query("""
            select l.documentId as id, sum(l.baseQuantity) - coalesce((
                select sum(r.baseQuantity) from StockDocumentLine r join StockDocument d on d.id = r.documentId
                where d.reversesId = l.documentId), 0) as quantity
            from StockDocumentLine l where l.documentId in :documentIds group by l.documentId""")
    List<QuantityById> notReversed(@Param("documentIds") Collection<UUID> documentIds);
}
