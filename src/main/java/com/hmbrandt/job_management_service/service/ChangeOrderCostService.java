package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.dto.cost.*;
import com.hmbrandt.job_management_service.entity.ChangeOrder;
import com.hmbrandt.job_management_service.entity.ChangeOrderCostLine;
import com.hmbrandt.job_management_service.entity.CostCategory;
import com.hmbrandt.job_management_service.entity.OrderTask;
import com.hmbrandt.job_management_service.exception.ConflictException;
import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.exception.ValidationException;
import com.hmbrandt.job_management_service.repository.ChangeOrderCostLineRepository;
import com.hmbrandt.job_management_service.repository.ChangeOrderRepository;
import com.hmbrandt.job_management_service.repository.OrderTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChangeOrderCostService {

    private static final String FINALIZED = "FINALIZED";
    private static final int MAX_DESCRIPTION_LENGTH = 500;
    private static final int AMOUNT_MAX_INTEGER_DIGITS = 8;   // change_orders.amount DECIMAL(10,2)
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    private final ChangeOrderRepository changeOrderRepository;
    private final OrderTaskRepository orderTaskRepository;
    private final ChangeOrderCostLineRepository costLineRepository;

    @Transactional(readOnly = true)
    public ChangeOrderCostsResponse getCosts(Long changeOrderId) {
        ChangeOrder changeOrder = findChangeOrder(changeOrderId);
        List<OrderTask> tasks = orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(changeOrderId);
        List<ChangeOrderCostLine> lines = costLineRepository.findByChangeOrderIdOrderByTaskIdAscIdAsc(changeOrderId);
        return buildResponse(changeOrder, tasks, lines);
    }

    /**
     * Reemplazo total de las líneas de costo. Orden de errores: 404 (no existe) → 409 (no FINALIZED)
     * → 400 (payload inválido, con todos los errores por campo).
     */
    @Transactional
    public ChangeOrderCostsResponse replaceCosts(Long changeOrderId, ChangeOrderCostsUpdateRequest request) {
        ChangeOrder changeOrder = findChangeOrder(changeOrderId);
        if (!FINALIZED.equals(changeOrder.getOrderStatus())) {
            throw new ConflictException("Costs can only be edited on FINALIZED change orders. Current status: "
                    + changeOrder.getOrderStatus());
        }

        List<OrderTask> tasks = orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(changeOrderId);
        List<ChangeOrderCostLine> existingLines = costLineRepository.findByChangeOrderIdOrderByTaskIdAscIdAsc(changeOrderId);

        // 1. Validación: no escribe nada, acumula todos los errores
        List<ValidatedLine> validatedLines = validate(request, tasks, existingLines);

        // null = el cliente no envió el ajuste: se conservan porcentaje y etiqueta guardados
        boolean adjustmentSent = request.adjustmentPercent() != null;
        BigDecimal adjustmentPercent = adjustmentSent ? request.adjustmentPercent() : changeOrder.getAdjustmentPercent();
        String adjustmentLabel = adjustmentSent
                ? ChangeOrderServiceImpl.normalizeLabel(request.adjustmentLabel())
                : changeOrder.getAdjustmentLabel();

        BigDecimal subtotal = sum(validatedLines.stream().map(ValidatedLine::total).toList());
        BigDecimal amount = subtotal.add(adjustmentAmount(subtotal, adjustmentPercent));
        String amountError = checkDigits(amount, AMOUNT_MAX_INTEGER_DIGITS, 2, "amount");
        if (amountError != null) {
            throw new ValidationException(List.of(new FieldErrorDetail("amount", amountError)));
        }

        // 2. Aplicación
        String currentUser = currentUser();
        LocalDateTime now = LocalDateTime.now();

        Set<Long> keptLineIds = new HashSet<>();
        List<ChangeOrderCostLine> toSave = new ArrayList<>();
        for (ValidatedLine validated : validatedLines) {
            ChangeOrderCostLine line = validated.existing();
            if (line == null) {
                line = new ChangeOrderCostLine();
                line.setChangeOrder(changeOrder);
                line.setTask(validated.task());
                line.setCreatedBy(currentUser);
            } else {
                keptLineIds.add(line.getId());
                line.setUpdatedBy(currentUser);
                line.setUpdatedAt(now);
            }
            applyLine(line, validated);
            toSave.add(line);
        }

        List<ChangeOrderCostLine> toDelete = existingLines.stream()
                .filter(line -> !keptLineIds.contains(line.getId()))
                .toList();

        List<ChangeOrderCostLine> savedLines;
        try {
            if (!toDelete.isEmpty()) {
                costLineRepository.deleteAll(toDelete);
            }
            savedLines = costLineRepository.saveAllAndFlush(toSave);
        } catch (DataIntegrityViolationException ex) {
            if (hasConstraint(ex, "chk_cost_line")) {
                throw new ValidationException(List.of(new FieldErrorDetail("",
                        "Cost line violates a database constraint: " + mostSpecificMessage(ex))));
            }
            throw ex;
        }

        // amount guardado = subtotal + ajuste
        changeOrder.setAmount(amount);
        if (adjustmentSent) {
            changeOrder.setAdjustmentPercent(adjustmentPercent);
            changeOrder.setAdjustmentLabel(adjustmentLabel);
        }
        changeOrder.setUpdatedBy(currentUser);
        changeOrder.setUpdatedAt(now);
        changeOrderRepository.save(changeOrder);

        return buildResponse(changeOrder, tasks, savedLines);
    }

    // ------------------------------------------------------------------
    // Validación
    // ------------------------------------------------------------------

    /** Línea ya validada y normalizada, lista para aplicarse. {@code existing == null} = línea nueva. */
    private record ValidatedLine(OrderTask task, ChangeOrderCostLine existing, CostCategory category,
                                 String description, BigDecimal quantity, BigDecimal hours,
                                 BigDecimal rate, BigDecimal total) {}

    private List<ValidatedLine> validate(ChangeOrderCostsUpdateRequest request,
                                         List<OrderTask> tasks,
                                         List<ChangeOrderCostLine> existingLines) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        List<ValidatedLine> validated = new ArrayList<>();

        if (request == null || request.tasks() == null) {
            throw new ValidationException(List.of(new FieldErrorDetail("tasks", "tasks is required.")));
        }

        errors.addAll(ChangeOrderServiceImpl.adjustmentErrors("",
                request.adjustmentPercent(), request.adjustmentLabel()));

        Map<Long, OrderTask> tasksById = tasks.stream()
                .collect(Collectors.toMap(OrderTask::getId, Function.identity()));
        Map<Long, ChangeOrderCostLine> existingById = existingLines.stream()
                .collect(Collectors.toMap(ChangeOrderCostLine::getId, Function.identity()));

        Set<Long> seenTaskIds = new HashSet<>();
        Set<Long> seenLineIds = new HashSet<>();

        for (int i = 0; i < request.tasks().size(); i++) {
            String taskPath = "tasks[" + i + "]";
            TaskCostsRequest taskRequest = request.tasks().get(i);
            if (taskRequest == null) {
                errors.add(new FieldErrorDetail(taskPath, "Task entry must not be null."));
                continue;
            }

            Long taskId = taskRequest.taskId();
            OrderTask task = null;
            if (taskId == null) {
                errors.add(new FieldErrorDetail(taskPath + ".taskId", "taskId is required."));
            } else if (!seenTaskIds.add(taskId)) {
                errors.add(new FieldErrorDetail(taskPath + ".taskId", "Duplicated taskId " + taskId + "."));
            } else {
                task = tasksById.get(taskId);
                if (task == null) {
                    errors.add(new FieldErrorDetail(taskPath + ".taskId",
                            "Task " + taskId + " does not belong to this change order."));
                }
            }

            if (taskRequest.lines() == null) {
                errors.add(new FieldErrorDetail(taskPath + ".lines", "lines is required."));
                continue;
            }

            for (int j = 0; j < taskRequest.lines().size(); j++) {
                String linePath = taskPath + ".lines[" + j + "]";
                CostLineRequest lineRequest = taskRequest.lines().get(j);
                if (lineRequest == null) {
                    errors.add(new FieldErrorDetail(linePath, "Cost line must not be null."));
                    continue;
                }
                ValidatedLine line = validateLine(lineRequest, linePath, task, taskId,
                        existingById, seenLineIds, errors);
                if (line != null) {
                    validated.add(line);
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return validated;
    }

    /** Valida todos los campos de la línea; devuelve null si alguno es inválido. */
    private ValidatedLine validateLine(CostLineRequest request, String path, OrderTask task, Long taskId,
                                       Map<Long, ChangeOrderCostLine> existingById, Set<Long> seenLineIds,
                                       List<FieldErrorDetail> errors) {
        int errorsBefore = errors.size();

        // id
        ChangeOrderCostLine existing = null;
        if (request.id() != null) {
            if (!seenLineIds.add(request.id())) {
                errors.add(new FieldErrorDetail(path + ".id", "Duplicated cost line id " + request.id() + "."));
            } else {
                existing = existingById.get(request.id());
                if (existing == null) {
                    errors.add(new FieldErrorDetail(path + ".id",
                            "Cost line " + request.id() + " does not belong to this change order."));
                } else if (taskId != null && !Objects.equals(existing.getTask().getId(), taskId)) {
                    errors.add(new FieldErrorDetail(path + ".id",
                            "Cost line " + request.id() + " does not belong to task " + taskId + "."));
                }
            }
        }

        // category
        CostCategory category = null;
        if (request.category() == null || request.category().isBlank()) {
            errors.add(new FieldErrorDetail(path + ".category", "category is required."));
        } else {
            category = CostCategory.parse(request.category()).orElse(null);
            if (category == null) {
                errors.add(new FieldErrorDetail(path + ".category", "Invalid category: " + request.category()
                        + ". Allowed: " + Arrays.toString(CostCategory.values()) + "."));
            }
        }

        // description
        String description = request.description() == null ? null : request.description().trim();
        if (description != null && description.isEmpty()) {
            description = null;
        }
        if (category == CostCategory.OTHER && description == null) {
            errors.add(new FieldErrorDetail(path + ".description", "description is required for category OTHER."));
        } else if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            errors.add(new FieldErrorDetail(path + ".description",
                    "description must be at most " + MAX_DESCRIPTION_LENGTH + " characters."));
        }

        // quantity
        BigDecimal quantity = request.quantity();
        if (quantity == null) {
            errors.add(new FieldErrorDetail(path + ".quantity", "quantity is required."));
        } else if (quantity.signum() <= 0) {
            errors.add(new FieldErrorDetail(path + ".quantity", "quantity must be greater than 0."));
        } else {
            addIfPresent(errors, path + ".quantity", checkDigits(quantity, 8, 4, "quantity"));
        }

        // hours
        BigDecimal hours = request.hours();
        if (hours != null) {
            if (hours.signum() <= 0) {
                errors.add(new FieldErrorDetail(path + ".hours", "hours must be greater than 0 when present."));
            } else {
                addIfPresent(errors, path + ".hours", checkDigits(hours, 8, 4, "hours"));
            }
        }

        // rate
        BigDecimal rate = request.rate();
        if (rate == null) {
            errors.add(new FieldErrorDetail(path + ".rate", "rate is required."));
        } else if (rate.signum() < 0) {
            errors.add(new FieldErrorDetail(path + ".rate", "rate must be greater than or equal to 0."));
        } else {
            addIfPresent(errors, path + ".rate", checkDigits(rate, 10, 2, "rate"));
        }

        if (errors.size() > errorsBefore) {
            return null;
        }

        // total (solo con campos numéricos válidos)
        BigDecimal total = calculateTotal(quantity, hours, rate);
        String totalError = checkDigits(total, 12, 2, "total");
        if (totalError != null) {
            errors.add(new FieldErrorDetail(path + ".total", totalError));
            return null;
        }

        // task inválida: el error ya está en tasks[i].taskId
        if (task == null) {
            return null;
        }

        return new ValidatedLine(task, existing, category, description, quantity, hours, rate, total);
    }

    private void applyLine(ChangeOrderCostLine line, ValidatedLine validated) {
        line.setCategory(validated.category());
        line.setCostDescription(validated.description());
        line.setQuantity(validated.quantity());
        line.setHours(validated.hours());
        line.setRate(validated.rate());
        line.setTotal(validated.total());
    }

    /**
     * Ajuste porcentual sobre el subtotal. Misma regla que el frontend y el PDF:
     * {@code round(subtotal × percent / 100, 2, HALF_UP)}; null se trata como 0.
     */
    public static BigDecimal adjustmentAmount(BigDecimal subtotal, BigDecimal percent) {
        BigDecimal base = subtotal == null ? BigDecimal.ZERO : subtotal;
        BigDecimal pct = percent == null ? BigDecimal.ZERO : percent;
        return base.multiply(pct).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal calculateTotal(BigDecimal quantity, BigDecimal hours, BigDecimal rate) {
        return quantity
                .multiply(hours != null ? hours : BigDecimal.ONE)
                .multiply(rate)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** Devuelve el mensaje de error o null si el valor cabe en la columna DECIMAL. */
    private String checkDigits(BigDecimal value, int maxInteger, int maxFraction, String field) {
        BigDecimal normalized = value.stripTrailingZeros();
        int fraction = Math.max(normalized.scale(), 0);
        int integer = normalized.precision() - normalized.scale();
        if (fraction > maxFraction || integer > maxInteger) {
            return field + " allows up to " + maxInteger + " integer digits and " + maxFraction + " decimals.";
        }
        return null;
    }

    private void addIfPresent(List<FieldErrorDetail> errors, String path, String message) {
        if (message != null) {
            errors.add(new FieldErrorDetail(path, message));
        }
    }

    // ------------------------------------------------------------------
    // Respuesta
    // ------------------------------------------------------------------

    private ChangeOrderCostsResponse buildResponse(ChangeOrder changeOrder,
                                                   List<OrderTask> tasks,
                                                   List<ChangeOrderCostLine> lines) {
        Map<Long, List<ChangeOrderCostLine>> linesByTask = lines.stream()
                .sorted(Comparator.comparing(ChangeOrderCostLine::getId,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .collect(Collectors.groupingBy(line -> line.getTask().getId(),
                        LinkedHashMap::new, Collectors.toList()));

        List<TaskCostsResponse> taskResponses = tasks.stream()
                .map(task -> {
                    List<ChangeOrderCostLine> taskLines = linesByTask.getOrDefault(task.getId(), List.of());
                    return new TaskCostsResponse(
                            task.getId(),
                            sum(taskLines.stream().map(ChangeOrderCostLine::getTotal).toList()),
                            taskLines.stream().map(this::toLineResponse).toList()
                    );
                })
                .toList();

        // Subtotal = líneas de las tareas activas (las mismas que se listan)
        BigDecimal subtotal = sum(taskResponses.stream().map(TaskCostsResponse::subtotal).toList());
        BigDecimal percent = changeOrder.getAdjustmentPercent() == null
                ? BigDecimal.ZERO : changeOrder.getAdjustmentPercent();
        BigDecimal adjustmentAmount = adjustmentAmount(subtotal, percent);

        return new ChangeOrderCostsResponse(
                changeOrder.getId(),
                subtotal,
                plain(percent),
                changeOrder.getAdjustmentLabel(),
                adjustmentAmount,
                subtotal.add(adjustmentAmount),
                taskResponses
        );
    }

    private CostLineResponse toLineResponse(ChangeOrderCostLine line) {
        return new CostLineResponse(
                line.getId(),
                line.getCategory().name(),
                line.getCostDescription(),
                plain(line.getQuantity()),
                plain(line.getHours()),
                line.getRate(),
                line.getTotal()
        );
    }

    /** 1.0000 -> 1, 6.5000 -> 6.5, 600.0000 -> 600 (evita notación 6E+2). */
    private BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private ChangeOrder findChangeOrder(Long changeOrderId) {
        return changeOrderRepository.findById(changeOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Change order not found with id: " + changeOrderId));
    }

    private String currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getName() != null) {
            return authentication.getName();
        }
        return "SYSTEM_FALLBACK";
    }

    private boolean hasConstraint(Throwable ex, String constraintName) {
        Throwable current = ex;
        while (current != null) {
            if (current.getMessage() != null && current.getMessage().contains(constraintName)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String mostSpecificMessage(DataIntegrityViolationException ex) {
        Throwable root = ex.getMostSpecificCause();
        return root.getMessage() != null ? root.getMessage() : ex.getMessage();
    }
}
