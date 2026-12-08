package com.hmbrandt.job_management_service.repository;

import com.hmbrandt.job_management_service.entity.ChangeOrderCostLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChangeOrderCostLineRepository extends JpaRepository<ChangeOrderCostLine, Long> {
    List<ChangeOrderCostLine> findByChangeOrderIdOrderByTaskIdAscIdAsc(Long changeOrderId);
}
