package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.dto.ChangeOrderResponseDTO;
import com.hmbrandt.job_management_service.dto.ChangeOrderUpdateDTO;
import com.hmbrandt.job_management_service.dto.UpdateOrderNumberRequest;
import com.hmbrandt.job_management_service.dto.cost.ChangeOrderCostsResponse;
import com.hmbrandt.job_management_service.dto.cost.ChangeOrderCostsUpdateRequest;
import com.hmbrandt.job_management_service.dto.notification.ChangeOrderRequestDto;
import com.hmbrandt.job_management_service.dto.notification.JobDataDto;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.hmbrandt.job_management_service.entity.ChangeOrder;
import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.GlobalExceptionHandler;
import com.hmbrandt.job_management_service.service.ChangeOrderCostService;
import com.hmbrandt.job_management_service.service.ChangeOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v2/job-management/change-order")
@RequiredArgsConstructor
@Tag(name = "Change Orders", description = "Change Order Management for Projects")
public class ChangeOrderController {

    private final ChangeOrderService service;
    private final ChangeOrderCostService costService;

    @PostMapping
    public ResponseEntity<ChangeOrderResponseDTO> create(
            @Valid @RequestBody ChangeOrderRequestDto request
    ) {
        ChangeOrderResponseDTO response = service.save(request.order(), request.job());
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @Operation(summary = "Update change order", description = "Finds an order by ID and updates its fields with the data from the DTO.")
    @PutMapping("/{id}")
    public ResponseEntity<ChangeOrderResponseDTO> udpate(
            @PathVariable Long id,
            @RequestBody ChangeOrderUpdateDTO updateDto
    ){
        ChangeOrderResponseDTO updatedOrder = service.update(id, updateDto);
        return ResponseEntity.ok(updatedOrder);
    }

    @PutMapping("/{id}/finalize")
    public ResponseEntity<ChangeOrderResponseDTO> finalizeOrder(
            @PathVariable Long id,
            @RequestBody JobDataDto job
    ) {
        ChangeOrderResponseDTO response = service.finalizeOrder(id, job);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}/approve")
    public ResponseEntity<ChangeOrderResponseDTO> approveOrder(@PathVariable Long id) {
        ChangeOrderResponseDTO response = service.approveOrder(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ChangeOrderResponseDTO> getById(@PathVariable Long id) {
        return ResponseEntity.ok(service.findById(id));
    }

    @Operation(summary = "Get change order costs",
            description = "Returns the cost lines of the change order grouped by task, with subtotals and amount.")
    @GetMapping("/{id}/costs")
    public ResponseEntity<ChangeOrderCostsResponse> getCosts(@PathVariable Long id) {
        return ResponseEntity.ok(costService.getCosts(id));
    }

    @Operation(summary = "Replace change order costs",
            description = "Full replace of the change order cost lines: id -> update, null id -> insert, "
                    + "missing lines are deleted. Totals and change order amount are recalculated.")
    @PutMapping("/{id}/costs")
    public ResponseEntity<ChangeOrderCostsResponse> replaceCosts(
            @PathVariable Long id,
            @RequestBody ChangeOrderCostsUpdateRequest request
    ) {
        return ResponseEntity.ok(costService.replaceCosts(id, request));
    }

    @GetMapping("/job/{jobId}")
    public ResponseEntity<List<ChangeOrderResponseDTO>> getByJobId(@PathVariable Long jobId) {
        return ResponseEntity.ok(service.findByJobId(jobId));
    }

    @GetMapping("/all")
    public ResponseEntity<List<ChangeOrderResponseDTO>> getAll() {
        return ResponseEntity.ok(service.findAll());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteById(@PathVariable Long id){
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/next-order-number")
    public ResponseEntity<NextOrderNumberResponse> getNextOrderNumber(@RequestParam Long jobId) {
        Integer nextNumber = service.getNextOrderNumber(jobId);
        return ResponseEntity.ok(new NextOrderNumberResponse(jobId, nextNumber));
    }

    public record NextOrderNumberResponse(Long jobId, Integer nextOrderNumber) {}

    /**
     * JSON ilegible (tipo incorrecto, sintaxis inválida o body vacío) → 400 con el formato del contrato:
     * { message, status, timestamp, errors: [{ path, message }] }. Solo aplica a este controller.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        FieldErrorDetail error = ex.getCause() instanceof JsonMappingException mappingEx
                && !mappingEx.getPath().isEmpty()
                ? new FieldErrorDetail(toPath(mappingEx.getPath()), "Invalid value")
                : new FieldErrorDetail("", "Malformed JSON request");
        return GlobalExceptionHandler.validationErrorResponse("Validation failed", List.of(error));
    }

    /** [tasks, 0, lines, 1, quantity] → tasks[0].lines[1].quantity */
    private static String toPath(List<JsonMappingException.Reference> references) {
        StringBuilder path = new StringBuilder();
        for (JsonMappingException.Reference reference : references) {
            if (reference.getFieldName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getFieldName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }

    @PatchMapping("/{id}/order-number")
    public ResponseEntity<ChangeOrder> updateOrderNumber(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOrderNumberRequest request) {
        ChangeOrder updated = service.updateOrderNumber(id, request);
        return ResponseEntity.ok(updated);
    }
}
