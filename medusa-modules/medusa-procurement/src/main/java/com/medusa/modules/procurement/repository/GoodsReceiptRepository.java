package com.medusa.modules.procurement.repository;

import com.medusa.modules.procurement.domain.GoodsReceiptStatus;
import com.medusa.modules.procurement.entity.GoodsReceipt;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface GoodsReceiptRepository extends Repository<GoodsReceipt, UUID> {

    GoodsReceipt saveAndFlush(GoodsReceipt receipt);

    Optional<GoodsReceipt> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Locks the receipt until the transaction ends, so two requests cannot change it together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GoodsReceipt g where g.id = :id and g.organizationId = :organizationId")
    Optional<GoodsReceipt> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    List<GoodsReceipt> findByOrganizationIdAndPurchaseOrderIdOrderByNumber(UUID organizationId, UUID purchaseOrderId);

    boolean existsByPurchaseOrderIdAndStatus(UUID purchaseOrderId, GoodsReceiptStatus status);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select g from GoodsReceipt g
            where g.organizationId = :organizationId
              and (:status is null or g.status = :status)
              and (:purchaseOrderId is null or g.purchaseOrderId = :purchaseOrderId)
              and (lower(g.number) like :pattern escape '\\'
                   or lower(coalesce(g.deliveryNote, '')) like :pattern escape '\\')""")
    Page<GoodsReceipt> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") GoodsReceiptStatus status,
            @Param("purchaseOrderId") UUID purchaseOrderId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
