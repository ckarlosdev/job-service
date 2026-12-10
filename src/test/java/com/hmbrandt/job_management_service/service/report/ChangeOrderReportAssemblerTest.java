package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.cost.ChangeOrderCostsResponse;
import com.hmbrandt.job_management_service.dto.cost.CostLineResponse;
import com.hmbrandt.job_management_service.dto.cost.TaskCostsResponse;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChangeOrderReportAssemblerTest {

    private static final long CO_ID = 20L;
    private static final ZoneId ZONE = ZoneId.of("America/Chicago");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T20:30:00Z"), ZONE);

    @Mock
    private ChangeOrderRepository changeOrderRepository;
    @Mock
    private OrderTaskRepository orderTaskRepository;
    @Mock
    private ChangeOrderCostService costService;
    @Mock
    private SignatureImageLoader signatureImageLoader;

    private ChangeOrderReportAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new ChangeOrderReportAssembler(changeOrderRepository, orderTaskRepository, costService,
                signatureImageLoader, CLOCK);
    }

    @Test
    void throwsNotFoundWhenChangeOrderDoesNotExist() {
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> assembler.assemble(CO_ID, ChangeOrderReportParams.EMPTY))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("20");
        verifyNoInteractions(orderTaskRepository, costService, signatureImageLoader);
    }

    @Test
    void buildsReportDataFromEntitiesAndCosts() {
        OrderTask demolition = task(19L, "Demolition");
        demolition.setForeman(1);
        demolition.setLabor(2);
        demolition.setOther(0);
        demolition.setTotalHours(new BigDecimal("6.00"));
        demolition.setComments("Work done after hours.");
        demolition.setEquipmentComments("Rented for two days.");
        demolition.setToolComments("  ");
        demolition.getEquipments().add(equipment(1L, "Skid steer", null));
        demolition.getEquipments().add(equipment(2L, "Removed lift", LocalDateTime.now()));
        demolition.getTools().add(tool(3L, "Demo hammer"));
        demolition.getDumpsters().add(dumpster(4L, "Drywall", "20 yd"));
        OrderTask cleanup = task(21L, null);

        ChangeOrder changeOrder = changeOrder();
        OrderSignature subcontractor = signature(7L, "SUBCONTRACTOR", "/uploads/signatures/a.png", null);
        subcontractor.setCreatedAt(LocalDateTime.of(2026, 12, 5, 23, 45));
        changeOrder.getSignatures().add(subcontractor);
        changeOrder.getSignatures().add(signature(8L, "OLD", "/uploads/signatures/b.png", LocalDateTime.now()));
        changeOrder.getSignatures().add(signature(9L, "CONTRACTOR", "/uploads/signatures/missing.png", null));

        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder));
        when(orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(CO_ID))
                .thenReturn(List.of(demolition, cleanup));
        when(costService.getCosts(CO_ID)).thenReturn(new ChangeOrderCostsResponse(CO_ID, new BigDecimal("300.00"), BigDecimal.ZERO, null, BigDecimal.ZERO, new BigDecimal("300.00"),
                List.of(
                        new TaskCostsResponse(19L, new BigDecimal("300.00"), List.of(new CostLineResponse(
                                100L, "DUMPSTER", "1/2 load", BigDecimal.ONE, null,
                                new BigDecimal("300.00"), new BigDecimal("300.00")))),
                        new TaskCostsResponse(21L, BigDecimal.ZERO.setScale(2), List.of())
                )));
        when(signatureImageLoader.loadAsDataUri("/uploads/signatures/a.png"))
                .thenReturn(Optional.of("data:image/png;base64,AAAA"));
        when(signatureImageLoader.loadAsDataUri("/uploads/signatures/missing.png")).thenReturn(Optional.empty());

        ChangeOrderReportData data = assembler.assemble(CO_ID,
                new ChangeOrderReportParams("2538", "Main St.", "Jane Foreman"));

        // Encabezado: entidad + parámetros de presentación; número = jobNumber-orderNumber(2 dígitos)
        assertThat(data.header().orderNumber()).isEqualTo(3);
        assertThat(data.header().changeOrderNumber()).isEqualTo("2538-03");
        assertThat(data.header().jobNumber()).isEqualTo("2538");
        assertThat(data.header().jobName()).isEqualTo("Main St.");
        assertThat(data.header().employeeName()).isEqualTo("Jane Foreman");
        // Sin ajuste: total = subtotal de costos
        assertThat(data.totals().subtotal()).isEqualByComparingTo("300.00");
        assertThat(data.totals().hasAdjustment()).isFalse();
        assertThat(data.totals().total()).isEqualByComparingTo("300.00");
        assertThat(data.header().amount()).isEqualByComparingTo("300.00");
        assertThat(data.generatedAt().getZone()).isEqualTo(ZONE);
        assertThat(data.generatedAt().getHour()).isEqualTo(14);

        assertThat(data.tasks()).hasSize(2);
        ChangeOrderReportData.TaskSection first = data.tasks().get(0);

        // Crew: personas, horas y comentario general
        assertThat(first.crew()).isEqualTo(new ChangeOrderReportData.Crew(1, 2, 0, new BigDecimal("6.00"),
                "Work done after hours."));

        // Recursos en una sola lista; los eliminados se excluyen y los comentarios vacíos no generan nota
        assertThat(first.resources()).containsExactly(
                new ChangeOrderReportData.ResourceItem("Equipment", "Skid steer", null, 1),
                new ChangeOrderReportData.ResourceItem("Tool", "Demo hammer", null, 2),
                new ChangeOrderReportData.ResourceItem("Dumpster", "Drywall", "20 yd", 1));
        assertThat(first.resourceNotes()).containsExactly(
                new ChangeOrderReportData.ResourceNote("Equipment", "Rented for two days."));

        // Costos dentro de su tarea, con categoría legible y subtotal
        assertThat(first.hasCosts()).isTrue();
        assertThat(first.costs()).hasSize(1);
        assertThat(first.costs().get(0).category()).isEqualTo("Dumpster");
        assertThat(first.costSubtotal()).isEqualByComparingTo("300.00");

        // Tarea sin nombre ni costos
        ChangeOrderReportData.TaskSection second = data.tasks().get(1);
        assertThat(second.name()).isEqualTo("Task #21");
        assertThat(second.hasCosts()).isFalse();
        assertThat(second.hasResources()).isFalse();

        // Firmas: eliminadas excluidas; las ilegibles quedan sin imagen; fecha de firma sin hora
        assertThat(data.signatures())
                .extracting(ChangeOrderReportData.SignatureBlock::role)
                .containsExactly("SUBCONTRACTOR", "CONTRACTOR");
        assertThat(data.signatures().get(0).imageDataUri()).isEqualTo("data:image/png;base64,AAAA");
        assertThat(data.signatures().get(0).signedDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(data.signatures().get(1).imageDataUri()).isNull();
        assertThat(data.signatures().get(1).signedDate()).isNull();
    }

    @Test
    void taskWithoutCostGroupHasNoCosts() {
        OrderTask unnamed = task(21L, " ");
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder()));
        when(orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(CO_ID))
                .thenReturn(List.of(unnamed));
        when(costService.getCosts(CO_ID)).thenReturn(new ChangeOrderCostsResponse(CO_ID, BigDecimal.TEN, BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.TEN, List.of()));

        ChangeOrderReportData data = assembler.assemble(CO_ID, ChangeOrderReportParams.EMPTY);

        assertThat(data.tasks().get(0).name()).isEqualTo("Task #21");
        assertThat(data.tasks().get(0).hasCosts()).isFalse();
        assertThat(data.tasks().get(0).costSubtotal()).isEqualByComparingTo("0");
        assertThat(data.header().jobNumber()).isNull();
        assertThat(data.header().changeOrderNumber()).isEqualTo("03");
    }

    @Test
    void appliesAdjustmentPercentToCostsSubtotal() {
        ChangeOrder changeOrder = changeOrder();
        changeOrder.setAdjustmentPercent(new BigDecimal("8.2500"));
        changeOrder.setAdjustmentLabel("Sales Tax");
        when(changeOrderRepository.findById(CO_ID)).thenReturn(Optional.of(changeOrder));
        when(orderTaskRepository.findByChangeOrderIdAndDeletedAtIsNullOrderByIdAsc(CO_ID)).thenReturn(List.of());
        when(costService.getCosts(CO_ID))
                .thenReturn(new ChangeOrderCostsResponse(CO_ID, new BigDecimal("300.00"), BigDecimal.ZERO, null, BigDecimal.ZERO, new BigDecimal("300.00"), List.of()));

        ChangeOrderReportData data = assembler.assemble(CO_ID, ChangeOrderReportParams.EMPTY);

        assertThat(data.totals().hasAdjustment()).isTrue();
        assertThat(data.totals().adjustmentLabel()).isEqualTo("Sales Tax");
        assertThat(data.totals().adjustmentAmount()).isEqualByComparingTo("24.75");
        assertThat(data.totals().total()).isEqualByComparingTo("324.75");
        // El "Amount" del encabezado muestra el total final, no el subtotal
        assertThat(data.header().amount()).isEqualByComparingTo("324.75");
    }

    @Test
    void totalsRoundAdjustmentHalfUpToCents() {
        // 100.01 × 8.875 % = 8.8758875 → 8.88
        ChangeOrderReportData.Totals totals =
                ChangeOrderReportAssembler.totals(new BigDecimal("100.01"), new BigDecimal("8.875"), null);
        assertThat(totals.adjustmentAmount()).isEqualByComparingTo("8.88");
        assertThat(totals.total()).isEqualByComparingTo("108.89");
        assertThat(totals.adjustmentPercentText()).isEqualTo("8.875");

        // 10.10 × 5 % = 0.505 → 0.51 (HALF_UP)
        assertThat(ChangeOrderReportAssembler.totals(new BigDecimal("10.10"), new BigDecimal("5"), null)
                .adjustmentAmount()).isEqualByComparingTo("0.51");
    }

    @Test
    void totalsTreatNullValuesAsZero() {
        ChangeOrderReportData.Totals totals = ChangeOrderReportAssembler.totals(null, null, null);
        assertThat(totals.subtotal()).isEqualByComparingTo("0");
        assertThat(totals.adjustmentAmount()).isEqualByComparingTo("0");
        assertThat(totals.total()).isEqualByComparingTo("0");
        assertThat(totals.hasAdjustment()).isFalse();
    }

    @Test
    void changeOrderNumberCombinesJobAndOrderNumber() {
        assertThat(ChangeOrderReportAssembler.changeOrderNumber("2538", 1)).isEqualTo("2538-01");
        assertThat(ChangeOrderReportAssembler.changeOrderNumber("2538", 12)).isEqualTo("2538-12");
        assertThat(ChangeOrderReportAssembler.changeOrderNumber("2538", 123)).isEqualTo("2538-123");
        assertThat(ChangeOrderReportAssembler.changeOrderNumber(null, 1)).isEqualTo("01");
        assertThat(ChangeOrderReportAssembler.changeOrderNumber("2538", null)).isEqualTo("2538");
        assertThat(ChangeOrderReportAssembler.changeOrderNumber(null, null)).isNull();
    }

    @Test
    void categoryLabelCapitalizesEnumName() {
        assertThat(ChangeOrderReportAssembler.categoryLabel("FOREMAN")).isEqualTo("Foreman");
        assertThat(ChangeOrderReportAssembler.categoryLabel(null)).isEmpty();
    }

    // ------------------------------------------------------------------

    private static ChangeOrder changeOrder() {
        ChangeOrder changeOrder = new ChangeOrder();
        changeOrder.setId(CO_ID);
        changeOrder.setJobId(5L);
        changeOrder.setOrderNumber(3);
        changeOrder.setOrderDate(LocalDate.of(2026, 12, 1));
        changeOrder.setOrderStatus("FINALIZED");
        changeOrder.setAmount(new BigDecimal("300.00"));
        changeOrder.setCreatedBy("jdoe");
        changeOrder.setSignatures(new ArrayList<>());
        changeOrder.setTasks(new ArrayList<>());
        return changeOrder;
    }

    private static OrderTask task(Long id, String name) {
        OrderTask task = new OrderTask();
        task.setId(id);
        task.setTaskName(name);
        task.setEquipments(new ArrayList<>());
        task.setTools(new ArrayList<>());
        task.setDumpsters(new ArrayList<>());
        return task;
    }

    private static TaskEquipment equipment(Long id, String name, LocalDateTime deletedAt) {
        TaskEquipment equipment = new TaskEquipment();
        equipment.setId(id);
        equipment.setEquipmentName(name);
        equipment.setQuantity(1);
        equipment.setDeletedAt(deletedAt);
        return equipment;
    }

    private static TaskTool tool(Long id, String name) {
        TaskTool tool = new TaskTool();
        tool.setId(id);
        tool.setToolName(name);
        tool.setQuantity(2);
        return tool;
    }

    private static TaskDumpster dumpster(Long id, String material, String size) {
        TaskDumpster dumpster = new TaskDumpster();
        dumpster.setId(id);
        dumpster.setMaterialType(material);
        dumpster.setDumpsterSize(size);
        dumpster.setQuantity(1);
        return dumpster;
    }

    private static OrderSignature signature(Long id, String role, String filePath, LocalDateTime deletedAt) {
        OrderSignature signature = new OrderSignature();
        signature.setId(id);
        signature.setSignatureRole(role);
        signature.setSignatureName(role + " name");
        signature.setFilePath(filePath);
        signature.setDeletedAt(deletedAt);
        return signature;
    }
}
