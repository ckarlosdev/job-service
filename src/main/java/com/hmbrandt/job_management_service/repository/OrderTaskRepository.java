package com.hmbrandt.job_management_service.repository;

import com.hmbrandt.job_management_service.entity.OrderTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderTaskRepository extends JpaRepository<OrderTask, Long> {
    List<OrderTask> findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(Long changeOrderId);
}
