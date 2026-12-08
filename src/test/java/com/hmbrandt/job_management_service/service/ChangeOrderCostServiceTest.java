package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.dto.cost.*;
import com.hmbrandt.job_management_service.entity.ChangeOrder;
import com.hmbrandt.job_management_service.entity.ChangeOrderCostLine;
import com.hmbrandt.job_management_service.entity.CostCategory;
import com.hmbrandt.job_management_service.entity.OrderTask;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.exception.ConflictException;
import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.ValidationException;
import com.hmbrandt.job_management_service.repository.ChangeOrderCostLineRepository;
import com.hmbrandt.job_management_service.repository.ChangeOrderRepository;
import com.hmbrandt.job_management_service.repository.OrderTaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChangeOrderCostServiceTest {

    private static final Long CO_ID = 20L;

    @Mock
    private ChangeOrderRepository changeOrderRepository;
    @Mock
    private OrderTaskRepository orderTaskRepository;
    @Mock
    private ChangeOrderCostLineRepository costLineRepository;

    @InjectMocks
    private ChangeOrderCostService service;

    private ChangeOrder changeOrder;
    private OrderTask task19;
    private OrderTask task21;

    @BeforeEach
    void setUp() {
        changeOrder = new ChangeOrder();
        changeOrder.setId(CO_ID);
        changeOrder.setOrderStatus("FINALIZED");
        changeOrder.setAmount(new BigDecimal("2782.00"));

        task19 = task(19L);
        task21 = task(21L);
    }

    // ---------------- GET ----------------

    @Test
    @DisplayName("GET agrupa por tarea e incluye tareas sin líneas con subtotal 0")
    void getCosts_groupsLinesByTask() {
        ChangeOrderCostLine foreman = line(5L, task19, CostCategory.FOREMAN, "1.0000", "6.0000", "117.00", "702.00");
        ChangeOrderCostLine labor = line(6L, task19, CostCategory.LABOR, "2.0000", "8.0000", "82.50", "1320.00");

        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder));
        when(orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(CO_ID))
                .thenReturn(List.of(task19, task21));
        when(costLineRepository.findByChangeOrderIdOrderByTaskIdAscIdAsc(CO_ID))
                .thenReturn(List.of(foreman, labor));

        ChangeOrderCostsResponse response = service.getCosts(CO_ID);

        assertThat(response.changeOrderId()).isEqualTo(CO_ID);
        assertThat(response.amount()).isEqualByComparingTo("2782.00");
        assertThat(response.tasks()).hasSize(2);

        TaskCostsResponse t19 = response.tasks().get(0);
        assertThat(t19.taskId()).isEqualTo(19L);
        assertThat(t19.subtotal()).isEqualByComparingTo("2022.00");
        assertThat(t19.lines()).extracting(CostLineResponse::id).containsExactly(5L, 6L);
        assertThat(t19.lines().get(0).quantity().toPlainString()).isEqualTo("1");
        assertThat(t19.lines().get(0).hours().toPlainString()).isEqualTo("6");

        TaskCostsResponse t21 = response.tasks().get(1);
        assertThat(t21.taskId()).isEqualTo(21L);
        assertThat(t21.subtotal()).isEqualByComparingTo("0");
        assertThat(t21.lines()).isEmpty();
    }

    @Test
    @DisplayName("GET lanza 404 si el change order no existe")
    void getCosts_notFound() {
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCosts(CO_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------------- PUT ----------------

    @Test
    @DisplayName("PUT actualiza, inserta, borra omitidas y recalcula amount")
    void replaceCosts_syncsLinesAndRecalculatesAmount() {
        ChangeOrderCostLine existingForeman = line(5L, task19, CostCategory.FOREMAN, "1.0000", "4.0000", "100.00", "400.00");
        ChangeOrderCostLine omittedSameTask = line(6L, task19, CostCategory.LABOR, "1.0000", "1.0000", "50.00", "50.00");
        ChangeOrderCostLine omittedOtherTask = line(7L, task21, CostCategory.TOOL, "1.0000", null, "20.00", "20.00");
        stubPutContext(List.of(existingForeman, omittedSameTask, omittedOtherTask));

        ChangeOrderCostsUpdateRequest request = new ChangeOrderCostsUpdateRequest(List.of(
                new TaskCostsRequest(19L, List.of(
                        new CostLineRequest(5L, "FOREMAN", null, bd("1"), bd("6"), bd("117.00")),
                        new CostLineRequest(null, "DUMPSTER", "1/2 load", bd("1"), null, bd("300.00"))
                ))
        ));

        ChangeOrderCostsResponse response = service.replaceCosts(CO_ID, request);

        // Totales calculados por el servidor
        assertThat(existingForeman.getTotal()).isEqualByComparingTo("702.00");
        assertThat(existingForeman.getUpdatedBy()).isNotNull();
        assertThat(existingForeman.getUpdatedAt()).isNotNull();

        // Borra las líneas omitidas, incluida la de la tarea no enviada
        ArgumentCaptor<List<ChangeOrderCostLine>> deleted = listCaptor();
        verify(costLineRepository).deleteAll(deleted.capture());
        assertThat(deleted.getValue()).extracting(ChangeOrderCostLine::getId).containsExactlyInAnyOrder(6L, 7L);

        // amount = 702 + 300, guardado en el change order
        assertThat(changeOrder.getAmount()).isEqualByComparingTo("1002.00");
        verify(changeOrderRepository).save(changeOrder);

        assertThat(response.amount()).isEqualByComparingTo("1002.00");
        TaskCostsResponse t19 = response.tasks().get(0);
        assertThat(t19.subtotal()).isEqualByComparingTo("1002.00");
        assertThat(t19.lines()).hasSize(2);
        CostLineResponse dumpster = t19.lines().get(1);
        assertThat(dumpster.id()).isNotNull();
        assertThat(dumpster.category()).isEqualTo("DUMPSTER");
        assertThat(dumpster.description()).isEqualTo("1/2 load");
        assertThat(dumpster.hours()).isNull();
        assertThat(dumpster.total()).isEqualByComparingTo("300.00");

        TaskCostsResponse t21 = response.tasks().get(1);
        assertThat(t21.lines()).isEmpty();
        assertThat(t21.subtotal()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("PUT con tasks vacío deja el change order sin líneas y amount 0")
    void replaceCosts_emptyPayloadClearsAll() {
        ChangeOrderCostLine existing = line(5L, task19, CostCategory.FOREMAN, "1.0000", "6.0000", "117.00", "702.00");
        stubPutContext(List.of(existing));

        ChangeOrderCostsResponse response = service.replaceCosts(CO_ID, new ChangeOrderCostsUpdateRequest(List.of()));

        verify(costLineRepository).deleteAll(List.of(existing));
        assertThat(response.amount()).isEqualByComparingTo("0");
        assertThat(changeOrder.getAmount()).isEqualByComparingTo("0");
    }

    @Test
    void calculateTotal_usesHoursWhenPresentAndRoundsHalfUp() {
        assertThat(ChangeOrderCostService.calculateTotal(bd("1"), bd("6"), bd("117.00"))).isEqualByComparingTo("702.00");
        assertThat(ChangeOrderCostService.calculateTotal(bd("1"), null, bd("300.00"))).isEqualByComparingTo("300.00");
        assertThat(ChangeOrderCostService.calculateTotal(bd("0.3333"), null, bd("10.00")).toPlainString()).isEqualTo("3.33");
        assertThat(ChangeOrderCostService.calculateTotal(bd("0.0005"), null, bd("10.00")).toPlainString()).isEqualTo("0.01");
    }

    // ---------------- PUT 409 ----------------

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "APPROVED"})
    @DisplayName("PUT responde 409 si el change order no está FINALIZED")
    void replaceCosts_notFinalized_409(String status) {
        changeOrder.setOrderStatus(status);
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder));

        assertThatThrownBy(() -> service.replaceCosts(CO_ID, new ChangeOrderCostsUpdateRequest(List.of())))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining(status);
        verifyNoInteractions(costLineRepository);
        verify(changeOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("El 409 por estado gana sobre los errores de validación")
    void replaceCosts_notFinalizedWithInvalidPayload_409() {
        changeOrder.setOrderStatus("DRAFT");
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder));

        assertThatThrownBy(() -> service.replaceCosts(CO_ID, request(99L, validLine(null, "FOO"))))
                .isInstanceOf(ConflictException.class);
    }

    // ---------------- PUT 400 ----------------

    @Test
    void replaceCosts_nullTasks_400() {
        stubPutContext(List.of());

        assertErrors(new ChangeOrderCostsUpdateRequest(null), "tasks");
    }

    @Test
    void replaceCosts_taskNotInChangeOrder_400() {
        stubPutContext(List.of());

        assertErrors(request(99L, validLine(null, "LABOR")), "tasks[0].taskId");
    }

    @Test
    void replaceCosts_duplicatedTaskId_400() {
        stubPutContext(List.of());

        assertErrors(new ChangeOrderCostsUpdateRequest(List.of(
                new TaskCostsRequest(19L, List.of()),
                new TaskCostsRequest(19L, List.of())
        )), "tasks[1].taskId");
    }

    @Test
    void replaceCosts_nullLines_400() {
        stubPutContext(List.of());

        assertErrors(new ChangeOrderCostsUpdateRequest(List.of(new TaskCostsRequest(19L, null))),
                "tasks[0].lines");
    }

    @Test
    void replaceCosts_invalidCategory_400() {
        stubPutContext(List.of());

        assertErrors(request(19L, validLine(null, "FOO")), "tasks[0].lines[0].category");
    }

    @Test
    void replaceCosts_otherWithoutDescription_400() {
        stubPutContext(List.of());

        assertErrors(request(19L, new CostLineRequest(null, "OTHER", "   ", bd("1"), null, bd("10.00"))),
                "tasks[0].lines[0].description");
    }

    @Test
    void replaceCosts_lineFromAnotherTask_400() {
        ChangeOrderCostLine lineOfTask21 = line(7L, task21, CostCategory.TOOL, "1.0000", null, "20.00", "20.00");
        stubPutContext(List.of(lineOfTask21));

        assertErrors(request(19L, validLine(7L, "TOOL")), "tasks[0].lines[0].id");
    }

    @Test
    void replaceCosts_unknownLineId_400() {
        stubPutContext(List.of());

        assertErrors(request(19L, validLine(123L, "TOOL")), "tasks[0].lines[0].id");
    }

    @Test
    void replaceCosts_invalidNumbers_400() {
        stubPutContext(List.of());

        assertErrors(request(19L, new CostLineRequest(null, "LABOR", null, bd("0"), null, bd("10.00"))),
                "tasks[0].lines[0].quantity");
        assertErrors(request(19L, new CostLineRequest(null, "LABOR", null, bd("1"), bd("0"), bd("10.00"))),
                "tasks[0].lines[0].hours");
        assertErrors(request(19L, new CostLineRequest(null, "LABOR", null, bd("1"), null, bd("-1.00"))),
                "tasks[0].lines[0].rate");
        assertErrors(request(19L, new CostLineRequest(null, "LABOR", null, bd("1"), null, bd("10.001"))),
                "tasks[0].lines[0].rate");
        assertErrors(request(19L, new CostLineRequest(null, "LABOR", null, bd("1.00001"), null, bd("10.00"))),
                "tasks[0].lines[0].quantity");
        assertErrors(request(19L, new CostLineRequest(null, "LABOR", null, null, null, null)),
                "tasks[0].lines[0].quantity", "tasks[0].lines[0].rate");
    }

    @Test
    @DisplayName("PUT devuelve todos los errores juntos y no escribe nada")
    void replaceCosts_collectsAllErrors_400() {
        stubPutContext(List.of());

        ChangeOrderCostsUpdateRequest request = new ChangeOrderCostsUpdateRequest(List.of(
                new TaskCostsRequest(19L, List.of(
                        new CostLineRequest(null, "FOO", null, bd("0"), null, bd("-5.00")),
                        validLine(null, "LABOR")
                )),
                new TaskCostsRequest(99L, List.of(
                        new CostLineRequest(null, "OTHER", null, bd("1"), null, bd("1.00"))
                ))
        ));

        assertErrors(request,
                "tasks[0].lines[0].category",
                "tasks[0].lines[0].quantity",
                "tasks[0].lines[0].rate",
                "tasks[1].taskId",
                "tasks[1].lines[0].description");

        verify(costLineRepository, never()).deleteAll(anyList());
        verify(costLineRepository, never()).saveAllAndFlush(anyList());
        verify(changeOrderRepository, never()).save(any());
    }

    // ---------------- helpers ----------------

    private void stubPutContext(List<ChangeOrderCostLine> existingLines) {
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder));
        lenient().when(orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(CO_ID))
                .thenReturn(List.of(task19, task21));
        lenient().when(costLineRepository.findByChangeOrderIdOrderByTaskIdAscIdAsc(CO_ID))
                .thenReturn(new ArrayList<>(existingLines));

        AtomicLong sequence = new AtomicLong(100);
        lenient().when(costLineRepository.saveAllAndFlush(anyList())).thenAnswer(invocation -> {
            Collection<ChangeOrderCostLine> lines = invocation.getArgument(0);
            lines.stream().filter(l -> l.getId() == null).forEach(l -> l.setId(sequence.incrementAndGet()));
            return new ArrayList<>(lines);
        });
        lenient().when(changeOrderRepository.save(any(ChangeOrder.class))).thenAnswer(i -> i.getArgument(0));
    }

    private void assertErrors(ChangeOrderCostsUpdateRequest request, String... expectedPaths) {
        assertThatThrownBy(() -> service.replaceCosts(CO_ID, request))
                .isInstanceOfSatisfying(ValidationException.class, ex -> {
                    assertThat(ex.getErrors())
                            .extracting(FieldErrorDetail::path)
                            .containsExactlyInAnyOrder(expectedPaths);
                    assertThat(ex.getErrors()).allSatisfy(e -> assertThat(e.message()).isNotBlank());
                });
    }

    private static ChangeOrderCostsUpdateRequest request(Long taskId, CostLineRequest line) {
        return new ChangeOrderCostsUpdateRequest(List.of(new TaskCostsRequest(taskId, List.of(line))));
    }

    private static CostLineRequest validLine(Long id, String category) {
        return new CostLineRequest(id, category, null, bd("1"), bd("2"), bd("10.00"));
    }

    private static OrderTask task(Long id) {
        OrderTask task = new OrderTask();
        task.setId(id);
        return task;
    }

    private static ChangeOrderCostLine line(Long id, OrderTask task, CostCategory category,
                                            String quantity, String hours, String rate, String total) {
        ChangeOrderCostLine line = new ChangeOrderCostLine();
        line.setId(id);
        line.setTask(task);
        line.setCategory(category);
        line.setQuantity(bd(quantity));
        line.setHours(hours == null ? null : bd(hours));
        line.setRate(bd(rate));
        line.setTotal(bd(total));
        line.setCreatedBy("test");
        return line;
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<List<ChangeOrderCostLine>> listCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
    }
}
