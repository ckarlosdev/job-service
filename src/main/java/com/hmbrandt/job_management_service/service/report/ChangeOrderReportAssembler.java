package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.cost.ChangeOrderCostsResponse;
import com.hmbrandt.job_management_service.dto.cost.CostLineResponse;
import com.hmbrandt.job_management_service.dto.cost.TaskCostsResponse;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.CostLine;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.Crew;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.Header;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.ResourceItem;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.ResourceNote;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.SignatureBlock;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.TaskSection;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.Totals;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportParams;
import com.hmbrandt.job_management_service.entity.ChangeOrder;
import com.hmbrandt.job_management_service.entity.OrderSignature;
import com.hmbrandt.job_management_service.entity.OrderTask;
import com.hmbrandt.job_management_service.entity.TaskDumpster;
import com.hmbrandt.job_management_service.entity.TaskEquipment;
import com.hmbrandt.job_management_service.entity.TaskTool;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.repository.ChangeOrderRepository;
import com.hmbrandt.job_management_service.repository.OrderTaskRepository;
import com.hmbrandt.job_management_service.service.ChangeOrderCostService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Carga el change order y lo transforma en {@link ChangeOrderReportData}.
 * <p>
 * Todo ocurre dentro de una transacción de solo lectura (las colecciones de las entidades son LAZY);
 * la generación del PDF, más lenta, la hace {@link ChangeOrderReportService} después y fuera de ella.
 * Reutiliza {@link ChangeOrderCostService#getCosts(Long)} para no duplicar la agrupación y los subtotales.
 */
@Component
public class ChangeOrderReportAssembler {

    static final String EQUIPMENT = "Equipment";
    static final String TOOL = "Tool";
    static final String DUMPSTER = "Dumpster";

    private final ChangeOrderRepository changeOrderRepository;
    private final OrderTaskRepository orderTaskRepository;
    private final ChangeOrderCostService costService;
    private final SignatureImageLoader signatureImageLoader;
    private final Clock clock;

    @Autowired
    public ChangeOrderReportAssembler(ChangeOrderRepository changeOrderRepository,
                                      OrderTaskRepository orderTaskRepository,
                                      ChangeOrderCostService costService,
                                      SignatureImageLoader signatureImageLoader,
                                      @Value("${application.report.time-zone:UTC}") String timeZone) {
        this(changeOrderRepository, orderTaskRepository, costService, signatureImageLoader,
                Clock.system(ZoneId.of(timeZone)));
    }

    ChangeOrderReportAssembler(ChangeOrderRepository changeOrderRepository,
                               OrderTaskRepository orderTaskRepository,
                               ChangeOrderCostService costService,
                               SignatureImageLoader signatureImageLoader,
                               Clock clock) {
        this.changeOrderRepository = changeOrderRepository;
        this.orderTaskRepository = orderTaskRepository;
        this.costService = costService;
        this.signatureImageLoader = signatureImageLoader;
        this.clock = clock;
    }

    /** @throws ResourceNotFoundException si el change order no existe o está eliminado (→ 404) */
    @Transactional(readOnly = true)
    public ChangeOrderReportData assemble(long changeOrderId, ChangeOrderReportParams params) {
        ChangeOrder changeOrder = changeOrderRepository.findById(changeOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Change order not found with id: " + changeOrderId));
        List<OrderTask> tasks = orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(changeOrderId);
        ChangeOrderCostsResponse costs = costService.getCosts(changeOrderId);

        Map<Long, TaskCostsResponse> costsByTask = costs.tasks().stream()
                .collect(Collectors.toMap(TaskCostsResponse::taskId, Function.identity(), (a, b) -> a));

        Totals totals = totals(costs.subtotal(), changeOrder.getAdjustmentPercent(), changeOrder.getAdjustmentLabel());

        return new ChangeOrderReportData(
                toHeader(changeOrder, params, totals),
                tasks.stream().map(task -> toTaskSection(task, costsByTask.get(task.getId()))).toList(),
                totals,
                toSignatureBlocks(changeOrder.getSignatures()),
                ZonedDateTime.now(clock)
        );
    }

    /**
     * Aplica el ajuste porcentual al subtotal. Misma regla que el frontend:
     * ajuste = round(subtotal × percent / 100, 2, HALF_UP); total = subtotal + ajuste.
     */
    static Totals totals(BigDecimal subtotal, BigDecimal adjustmentPercent, String adjustmentLabel) {
        BigDecimal base = subtotal == null ? BigDecimal.ZERO : subtotal;
        BigDecimal percent = adjustmentPercent == null ? BigDecimal.ZERO : adjustmentPercent;
        BigDecimal adjustmentAmount = ChangeOrderCostService.adjustmentAmount(base, percent);
        BigDecimal total = base.add(adjustmentAmount).setScale(2, RoundingMode.HALF_UP);
        return new Totals(base.setScale(2, RoundingMode.HALF_UP), percent, adjustmentLabel, adjustmentAmount, total);
    }

    private Header toHeader(ChangeOrder changeOrder, ChangeOrderReportParams params, Totals totals) {
        return new Header(
                changeOrder.getId(),
                changeOrder.getOrderNumber(),
                changeOrderNumber(params.jobNumber(), changeOrder.getOrderNumber()),
                changeOrder.getOrderDate(),
                totals.total(),
                params.jobNumber(),
                params.jobName(),
                params.employeeName(),
                changeOrder.getCreatedBy()
        );
    }

    /** {@code 2538} + {@code 1} → {@code 2538-01}. Sin Job, solo el número de orden. */
    static String changeOrderNumber(String jobNumber, Integer orderNumber) {
        String order = orderNumber == null ? null : String.format(Locale.ROOT, "%02d", orderNumber);
        if (jobNumber == null) {
            return order;
        }
        return order == null ? jobNumber : jobNumber + "-" + order;
    }

    private TaskSection toTaskSection(OrderTask task, TaskCostsResponse taskCosts) {
        List<CostLine> costLines = taskCosts == null
                ? List.of()
                : taskCosts.lines().stream().map(this::toCostLine).toList();
        BigDecimal subtotal = taskCosts == null ? BigDecimal.ZERO : taskCosts.subtotal();

        return new TaskSection(
                taskName(task),
                blankToNull(task.getTaskDescription()),
                new Crew(task.getForeman(), task.getLabor(), task.getOther(), task.getTotalHours(),
                        blankToNull(task.getComments())),
                toResources(task),
                toResourceNotes(task),
                costLines,
                subtotal
        );
    }

    private List<ResourceItem> toResources(OrderTask task) {
        List<ResourceItem> items = new ArrayList<>();
        active(task.getEquipments(), e -> e.getDeletedAt() == null, TaskEquipment::getId)
                .forEach(e -> items.add(new ResourceItem(EQUIPMENT, e.getEquipmentName(), null, e.getQuantity())));
        active(task.getTools(), t -> t.getDeletedAt() == null, TaskTool::getId)
                .forEach(t -> items.add(new ResourceItem(TOOL, t.getToolName(), null, t.getQuantity())));
        active(task.getDumpsters(), d -> d.getDeletedAt() == null, TaskDumpster::getId)
                .forEach(d -> items.add(new ResourceItem(DUMPSTER, d.getMaterialType(), d.getDumpsterSize(),
                        d.getQuantity())));
        return items;
    }

    private List<ResourceNote> toResourceNotes(OrderTask task) {
        List<ResourceNote> notes = new ArrayList<>();
        addNote(notes, EQUIPMENT, task.getEquipmentComments());
        addNote(notes, TOOL, task.getToolComments());
        addNote(notes, DUMPSTER, task.getDumpsterComments());
        return notes;
    }

    private static void addNote(List<ResourceNote> notes, String type, String comment) {
        String clean = blankToNull(comment);
        if (clean != null) {
            notes.add(new ResourceNote(type, clean));
        }
    }

    private CostLine toCostLine(CostLineResponse line) {
        return new CostLine(categoryLabel(line.category()), line.description(), line.quantity(),
                line.hours(), line.rate(), line.total());
    }

    private List<SignatureBlock> toSignatureBlocks(List<OrderSignature> signatures) {
        return active(signatures, s -> s.getDeletedAt() == null, OrderSignature::getId).stream()
                .map(s -> new SignatureBlock(
                        s.getSignatureRole(),
                        s.getSignatureName(),
                        signatureImageLoader.loadAsDataUri(s.getFilePath()).orElse(null),
                        s.getCreatedAt() == null ? null : s.getCreatedAt().toLocalDate()))
                .toList();
    }

    private static String taskName(OrderTask task) {
        String name = blankToNull(task.getTaskName());
        return name == null ? "Task #" + task.getId() : name;
    }

    /** FOREMAN → Foreman, OTHER → Other. */
    static String categoryLabel(String category) {
        if (category == null || category.isEmpty()) {
            return "";
        }
        String lower = category.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /**
     * Los recursos de las tareas y las firmas tienen borrado lógico ({@code deletedAt}) sin {@code @SQLRestriction}
     * en todas las entidades, por eso se filtran aquí. Orden estable por ID.
     */
    private static <T> List<T> active(Collection<T> items, Predicate<T> isActive, Function<T, Long> id) {
        if (items == null) {
            return List.of();
        }
        return items.stream()
                .filter(isActive)
                .sorted(Comparator.comparing(id, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}
