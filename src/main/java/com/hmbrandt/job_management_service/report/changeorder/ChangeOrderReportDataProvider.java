package com.hmbrandt.job_management_service.report.changeorder;

import com.hmbrandt.job_management_service.dto.cost.ChangeOrderCostsResponse;
import com.hmbrandt.job_management_service.dto.cost.CostLineResponse;
import com.hmbrandt.job_management_service.dto.cost.TaskCostsResponse;
import com.hmbrandt.job_management_service.entity.ChangeOrder;
import com.hmbrandt.job_management_service.entity.OrderSignature;
import com.hmbrandt.job_management_service.entity.OrderTask;
import com.hmbrandt.job_management_service.entity.TaskDumpster;
import com.hmbrandt.job_management_service.entity.TaskEquipment;
import com.hmbrandt.job_management_service.entity.TaskTool;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.CostGroup;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.CostLine;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.CostSummary;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.DumpsterLine;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.Header;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.ResourceLine;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.SignatureBlock;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.TaskSection;
import com.hmbrandt.job_management_service.repository.ChangeOrderRepository;
import com.hmbrandt.job_management_service.repository.OrderTaskRepository;
import com.hmbrandt.job_management_service.service.ChangeOrderCostService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Obtiene los datos del change order y los transforma en {@link ChangeOrderReportData}.
 * <p>
 * Todo ocurre dentro de una transacción de solo lectura (las colecciones de las entidades son LAZY);
 * la generación del PDF, más lenta, se hace después y fuera de ella, sin retener la conexión a la BD.
 * Reutiliza {@link ChangeOrderCostService#getCosts(Long)} para no duplicar la agrupación y los subtotales.
 */
@Component
public class ChangeOrderReportDataProvider {

    private final ChangeOrderRepository changeOrderRepository;
    private final OrderTaskRepository orderTaskRepository;
    private final ChangeOrderCostService costService;
    private final SignatureImageLoader signatureImageLoader;
    private final Clock clock;

    @Autowired
    public ChangeOrderReportDataProvider(ChangeOrderRepository changeOrderRepository,
                                         OrderTaskRepository orderTaskRepository,
                                         ChangeOrderCostService costService,
                                         SignatureImageLoader signatureImageLoader,
                                         @Value("${application.report.time-zone:UTC}") String timeZone) {
        this(changeOrderRepository, orderTaskRepository, costService, signatureImageLoader,
                Clock.system(ZoneId.of(timeZone)));
    }

    ChangeOrderReportDataProvider(ChangeOrderRepository changeOrderRepository,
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
    public ChangeOrderReportData load(long changeOrderId, ChangeOrderReportParams params) {
        ChangeOrder changeOrder = changeOrderRepository.findById(changeOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Change order not found with id: " + changeOrderId));
        List<OrderTask> tasks = orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(changeOrderId);
        ChangeOrderCostsResponse costs = costService.getCosts(changeOrderId);

        return new ChangeOrderReportData(
                toHeader(changeOrder, params),
                tasks.stream().map(this::toTaskSection).toList(),
                toCostSummary(costs, tasks),
                toSignatureBlocks(changeOrder.getSignatures()),
                ZonedDateTime.now(clock)
        );
    }

    private Header toHeader(ChangeOrder changeOrder, ChangeOrderReportParams params) {
        return new Header(
                changeOrder.getId(),
                changeOrder.getOrderNumber(),
                changeOrder.getOrderDate(),
                changeOrder.getOrderStatus(),
                changeOrder.getAmount(),
                params.jobNumber(),
                params.jobName(),
                params.employeeName(),
                changeOrder.getCreatedBy(),
                changeOrder.getCreatedAt()
        );
    }

    private TaskSection toTaskSection(OrderTask task) {
        return new TaskSection(
                task.getTaskName(),
                task.getTaskDescription(),
                task.getForeman(),
                task.getLabor(),
                task.getOther(),
                task.getTotalHours(),
                task.getComments(),
                active(task.getEquipments(), e -> e.getDeletedAt() == null, TaskEquipment::getId).stream()
                        .map(e -> new ResourceLine(e.getEquipmentName(), e.getQuantity()))
                        .toList(),
                task.getEquipmentComments(),
                active(task.getTools(), t -> t.getDeletedAt() == null, TaskTool::getId).stream()
                        .map(t -> new ResourceLine(t.getToolName(), t.getQuantity()))
                        .toList(),
                task.getToolComments(),
                active(task.getDumpsters(), d -> d.getDeletedAt() == null, TaskDumpster::getId).stream()
                        .map(d -> new DumpsterLine(d.getMaterialType(), d.getDumpsterSize(), d.getQuantity()))
                        .toList(),
                task.getDumpsterComments()
        );
    }

    /** Solo grupos con líneas; el nombre de la tarea sale de las tareas activas. */
    private CostSummary toCostSummary(ChangeOrderCostsResponse costs, List<OrderTask> tasks) {
        Map<Long, String> taskNames = tasks.stream()
                .collect(Collectors.toMap(OrderTask::getId, this::taskName));

        List<CostGroup> groups = costs.tasks().stream()
                .filter(group -> !group.lines().isEmpty())
                .map(group -> toCostGroup(group, taskNames))
                .toList();

        return new CostSummary(groups, costs.amount());
    }

    private CostGroup toCostGroup(TaskCostsResponse group, Map<Long, String> taskNames) {
        List<CostLine> lines = group.lines().stream().map(this::toCostLine).toList();
        String taskName = taskNames.getOrDefault(group.taskId(), "Task #" + group.taskId());
        return new CostGroup(taskName, lines, group.subtotal());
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
                        signatureImageLoader.loadAsDataUri(s.getFilePath()).orElse(null)))
                .toList();
    }

    private String taskName(OrderTask task) {
        String name = task.getTaskName();
        return name == null || name.isBlank() ? "Task #" + task.getId() : name;
    }

    /** FOREMAN → Foreman, OTHER → Other. */
    static String categoryLabel(String category) {
        if (category == null || category.isEmpty()) {
            return "";
        }
        String lower = category.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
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
