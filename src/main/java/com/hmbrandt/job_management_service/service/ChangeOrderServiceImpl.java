package com.hmbrandt.job_management_service.service;


import com.hmbrandt.job_management_service.client.NotificationClient;
import com.hmbrandt.job_management_service.dto.*;
import com.hmbrandt.job_management_service.dto.create.ChangeOrderCreateDto;
import com.hmbrandt.job_management_service.dto.notification.JobDataDto;
import com.hmbrandt.job_management_service.entity.*;
import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.exception.ValidationException;
import com.hmbrandt.job_management_service.repository.ChangeOrderRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChangeOrderServiceImpl implements ChangeOrderService {

    private final ChangeOrderRepository repository;
    private final NotificationClient notificationClient;
    private static final Logger log = LoggerFactory.getLogger(ChangeOrderServiceImpl.class);

    @Transactional(readOnly = true)
    public Integer getNextOrderNumber(Long jobId) {
        return repository.findNextOrderNumberByJobId(jobId);
    }

    @Transactional
    public ChangeOrder updateOrderNumber(Long changeOrderId, UpdateOrderNumberRequest request) {
        ChangeOrder changeOrder = repository.findById(changeOrderId)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException(
                        "ChangeOrder not found with id: " + changeOrderId));

        changeOrder.setOrderNumber(request.orderNumber());
        // @LastModifiedBy y @LastModifiedDate se actualizan automáticamente vía AuditingEntityListener
        return repository.save(changeOrder);
    }


    @Override
    @Transactional
    public ChangeOrderResponseDTO save(ChangeOrderCreateDto dto, JobDataDto job) {
        validateAdjustment("order.", dto.adjustmentPercent(), dto.adjustmentLabel());

        // 1. Obtener el usuario actual para la auditoría interna
        String currentUser = SecurityContextHolder.getContext().getAuthentication().getName();

        // 2. Determinar si estamos actualizando una orden existente o creando una nueva
        ChangeOrder changeOrder;
        if (dto.id() != null) {
            // Si el DTO trae ID, buscamos la orden real existente en la BD
            changeOrder = repository.findById(dto.id())
                    .orElseThrow(() -> new EntityNotFoundException("ChangeOrder not found with id: " + dto.id()));
        } else {
            // Si no trae ID, es una entidad nueva
            changeOrder = new ChangeOrder();
            changeOrder.setCreatedBy(currentUser);
        }

        // Actualizar campos principales
        changeOrder.setJobId(dto.jobId());
        changeOrder.setEmployeeId(dto.employeeId());
        changeOrder.setOrderDate(dto.orderDate());
        changeOrder.setOrderNumber(dto.orderNumber());
        changeOrder.setAmount(dto.amount());
        changeOrder.setAdjustmentPercent(dto.adjustmentPercent() != null ? dto.adjustmentPercent() : BigDecimal.ZERO);
        changeOrder.setAdjustmentLabel(normalizeLabel(dto.adjustmentLabel()));
        changeOrder.setOrderStatus(dto.orderStatus());
        changeOrder.setUpdatedBy(currentUser);

        // 3. Mapear la lista de Tareas si el DTO las incluye
        if (dto.tasks() != null) {
            List<OrderTask> tasks = dto.tasks().stream().map(taskDto -> {
                OrderTask task = new OrderTask();
                task.setTaskName(taskDto.taskName());
                task.setTaskDescription(taskDto.taskDescription());
                task.setForeman(taskDto.foreman());
                task.setLabor(taskDto.labor());
                task.setOther(taskDto.other());
                task.setTotalHours(taskDto.totalHours());
                task.setComments(taskDto.comments());
                task.setEquipmentComments(taskDto.equipmentComments());
                task.setToolComments(taskDto.toolComments());
                task.setDumpsterComments(taskDto.dumpsterComments());

                task.setChangeOrder(changeOrder);
                task.setCreatedBy(currentUser);
                task.setUpdatedBy(currentUser);

                if (taskDto.equipments() != null) {
                    List<TaskEquipment> equipments = taskDto.equipments().stream().map(equipDto -> {
                        TaskEquipment equip = new TaskEquipment();
                        equip.setEquipmentName(equipDto.equipmentName());
                        equip.setQuantity(equipDto.quantity());
                        equip.setCreatedBy(currentUser);
                        equip.setOrderTask(task);
                        return equip;
                    }).toList();
                    task.setEquipments(equipments);
                }

                if (taskDto.tools() != null) {
                    List<TaskTool> tools = taskDto.tools().stream().map(toolDto -> {
                        TaskTool tool = new TaskTool();
                        tool.setToolName(toolDto.toolName());
                        tool.setQuantity(toolDto.quantity());
                        tool.setCreatedBy(currentUser);
                        tool.setOrderTask(task);
                        return tool;
                    }).toList();
                    task.setTools(tools);
                }

                if (taskDto.dumpsters() != null) {
                    List<TaskDumpster> dumpsters = taskDto.dumpsters().stream().map(dumpDto -> {
                        TaskDumpster dumpster = new TaskDumpster();
                        dumpster.setMaterialType(dumpDto.materialType());
                        dumpster.setDumpsterSize(dumpDto.dumpsterSize());
                        dumpster.setQuantity(dumpDto.quantity());
                        dumpster.setCreatedBy(currentUser);
                        dumpster.setOrderTask(task);
                        return dumpster;
                    }).toList();
                    task.setDumpsters(dumpsters);
                }

                return task;
            }).toList();

            // En caso de actualización, limpia y reemplaza la lista de tareas
            if (changeOrder.getTasks() != null) {
                changeOrder.getTasks().clear();
                changeOrder.getTasks().addAll(tasks);
            } else {
                changeOrder.setTasks(tasks);
            }
        }

        // 4. Lógica de firmas con validación segura de Base64
        if (dto.signatures() != null) {
            List<OrderSignature> existingSignatures = changeOrder.getSignatures();
            if (existingSignatures == null) {
                existingSignatures = new ArrayList<>();
                changeOrder.setSignatures(existingSignatures);
            }

            for (var sigDto : dto.signatures()) {
                Optional<OrderSignature> existingSigOpt = existingSignatures.stream()
                        .filter(sig -> Objects.equals(
                                sig.getSignatureRole(),
                                sigDto.signatureRole()
                        ))
                        .findFirst();

                // Verificamos si realmente viene una cadena Base64 válida para guardar
                String signatureData = sigDto.signatureData();

                boolean hasNewBase64Data =
                        signatureData != null
                                && !signatureData.isBlank()
                                && signatureData.startsWith("data:image/");

                if (existingSigOpt.isPresent()) {
                    // --- CASO A: LA FIRMA YA EXISTÍA EN LA BD ---
                    OrderSignature existingSig = existingSigOpt.get();

                    if (hasNewBase64Data) {
                        String oldPath = existingSig.getFilePath();

                        String newStoredPath =
                                saveSignatureToDisk(signatureData);

                        existingSig.setFilePath(newStoredPath);
                        existingSig.setSignatureName(sigDto.signatureName());
                        existingSig.setCreatedBy(currentUser);

                        // Opcional:
                        // eliminarOldSignatureFile(oldPath);
                    }
                    // Si 'hasNewBase64Data' es false, no se hace nada: se conserva la firma y el filePath existente en la BD.

                } else {
                    // --- CASO B: ES UNA FIRMA NUEVA PARA ESTE ROL ---
                    if (hasNewBase64Data) {
                        OrderSignature newSignature = new OrderSignature();
                        newSignature.setSignatureRole(sigDto.signatureRole());
                        newSignature.setSignatureName(sigDto.signatureName());

                        String storedPath = saveSignatureToDisk(sigDto.signatureData());
                        newSignature.setFilePath(storedPath);

                        newSignature.setChangeOrder(changeOrder);
                        newSignature.setCreatedBy(currentUser);

                        existingSignatures.add(newSignature);
                    }
                }
            }
        }

        ChangeOrder savedOrder = repository.save(changeOrder);
        createNotification(savedOrder, currentUser, job, "NEW");
        return mapToDto(savedOrder);
    }

    @Override
    @Transactional
    public ChangeOrderResponseDTO finalizeOrder(Long orderId, JobDataDto job) {
        String currentUser = "SYSTEM_FALLBACK"; // Valor por defecto por si falla

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            currentUser = authentication.getName();
        } else {
            log.warn("The request to finalize the order #{} It arrived without authentication. SYSTEM_FALLBACK will be used.", orderId);
        }

        ChangeOrder order = repository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("order not found with id: " + orderId));

        order.setOrderStatus("FINALIZED");
        order.setUpdatedBy(currentUser);

        repository.save(order);
        createNotification(order, currentUser, job, "FINALIZED");

        return mapToDto(order);
    }

    private void createNotification(
            ChangeOrder savedReport,
            String currentUser,
            JobDataDto job,
            String type
    ) {
        String htmlBody = messageFormat(
                savedReport,
                currentUser,
                job,
                type
        );

        String recipients = getNotificationRecipients();

        String subject = "No Subject";
        switch(type){

            case "NEW" -> subject = "New change order created Job #" + job.number();
            case "FINALIZED" -> subject = "Change Order Finalized Job #" + job.number();
            default -> subject = "Change Order Updated Job #" + job.number();
        }


        notificationClient.sendEmailNotification(
                recipients,
                subject,
                htmlBody
        );
    }

    private String getNotificationRecipients() {
        Path path = Paths.get("/app/config/recipients.txt");
        try {
            if (Files.exists(path)) {
                List<String> lines = Files.readAllLines(path);
                // Filtra líneas vacías o comentarios (#) y las une separadas por coma
                String recipients = lines.stream()
                        .map(String::trim)
                        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                        .reduce((a, b) -> a + "," + b)
                        .orElse("apaddock@hmbrandt.com"); // Fallback si el archivo está vacío
                return recipients;
            }
        } catch (Exception e) {
            log.error("Error reading the recipient file recipients.txt: {}", e.getMessage());
        }
        return "apaddock@hmbrandt.com"; // Fallback por defecto si no existe el archivo
    }

    @Override
    @Transactional
    public ChangeOrderResponseDTO approveOrder(Long orderId) {
        String currentUser = "SYSTEM_FALLBACK";

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            currentUser = authentication.getName();
        } else {
            System.out.println(">>> ALERTA: La petición de aprobación llegó sin autenticación");
        }

        ChangeOrder order = repository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        // Opcional: Regla de negocio para evitar aprobaciones si no está en DRAFT
        if (!"DRAFT".equals(order.getOrderStatus())) {
            throw new IllegalStateException("Only DRAFT orders can be approved.");
        }

        order.setOrderStatus("APPROVED");
        order.setUpdatedBy(currentUser);

        repository.save(order);
        return mapToDto(order);
    }

    @Override
    @Transactional
    public ChangeOrderResponseDTO update(Long id, ChangeOrderUpdateDTO dto) {
        validateAdjustment("", dto.adjustmentPercent(), dto.adjustmentLabel());

        // 1. Buscar la entidad existente o lanzar error si no existe
        ChangeOrder order = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("order not found with id: " + id));

        String currentUser; // Valor por defecto por si falla

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            currentUser = authentication.getName();
            System.out.println(">>> USUARIO AUTENTICADO ENCONTRADO: " + currentUser);
        } else {
            currentUser = "SYSTEM_FALLBACK";
            System.out.println(">>> ALERTA: La petición llegó SIN autenticación o el contexto es NULL");
        }

        if ("FINALIZED".equals(order.getOrderStatus())) {
            throw new IllegalStateException("Locked documents cannot be updated");
        }

        order.setEmployeeId(dto.employeeId());
        order.setOrderDate(dto.orderDate());
        order.setOrderNumber(dto.orderNumber());
        order.setAmount(dto.amount());
        // null = el cliente no envió el ajuste: se conservan porcentaje y etiqueta guardados
        if (dto.adjustmentPercent() != null) {
            order.setAdjustmentPercent(dto.adjustmentPercent());
            order.setAdjustmentLabel(normalizeLabel(dto.adjustmentLabel()));
        }
        order.setOrderStatus(dto.orderStatus());
        order.setUpdatedBy(currentUser);
        order.setUpdatedAt(LocalDateTime.now());

        if (dto.tasks() != null) {
            for (OrderTask existingTask : order.getTasks()) {
                boolean updateTask = dto.tasks().stream()
                        .anyMatch(t -> t.id() != null && t.id().equals(existingTask.getId()));

                if (!updateTask) {
                    existingTask.setDeletedAt(LocalDateTime.now());
                    existingTask.setUpdatedBy(currentUser);

                    if (existingTask.getEquipments() != null) {
                        existingTask.getEquipments().forEach(eq -> eq.setDeletedAt(LocalDateTime.now()));
                    }

                    if (existingTask.getTools() != null) {
                        existingTask.getTools().forEach(eq -> eq.setDeletedAt(LocalDateTime.now()));
                    }

                    if (existingTask.getDumpsters() != null) {
                        existingTask.getDumpsters().forEach(eq -> eq.setDeletedAt(LocalDateTime.now()));
                    }
                }
            }

            dto.tasks().forEach(taskDto -> {

                if (taskDto.id() == null) {
                    OrderTask newTaskEntity = mapTaskToEntity(taskDto);
                    newTaskEntity.setChangeOrder(order);
                    newTaskEntity.setCreatedBy(currentUser);
                    newTaskEntity.setUpdatedBy(currentUser);
                    order.getTasks().add(newTaskEntity);
                } else {
                    OrderTask taskToUpdate = order.getTasks().stream()
                            .filter(t -> t.getId().equals(taskDto.id()))
                            .findFirst()
                            .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

                    taskToUpdate.setTaskName(taskDto.taskName());
                    taskToUpdate.setTaskDescription(taskDto.taskDescription());
                    taskToUpdate.setForeman(taskDto.foreman());
                    taskToUpdate.setLabor(taskDto.labor());
                    taskToUpdate.setOther(taskDto.other());
                    taskToUpdate.setTotalHours(taskDto.totalHours());
                    taskToUpdate.setComments(taskDto.comments());
                    taskToUpdate.setEquipmentComments(taskDto.equipmentComments());
                    taskToUpdate.setToolComments(taskDto.toolComments());
                    taskToUpdate.setDumpsterComments(taskDto.dumpsterComments());

                    taskToUpdate.setUpdatedBy(currentUser);
                    taskToUpdate.setUpdatedAt(LocalDateTime.now());

                    if (taskDto.equipments() != null) {
                        taskToUpdate.getEquipments().clear(); // Limpia los viejos en memoria
                        taskDto.equipments().forEach(eqDto -> {
                            TaskEquipment eqEntity = mapEquipmentToEntity(eqDto, currentUser);
                            eqEntity.setOrderTask(taskToUpdate);
                            taskToUpdate.getEquipments().add(eqEntity);
                        });
                    }

                    // 2. Herramientas
                    if (taskDto.tools() != null) {
                        taskToUpdate.getTools().clear();
                        taskDto.tools().forEach(toolDto -> {
                            TaskTool toolEntity = mapToolToEntity(toolDto, currentUser);
                            toolEntity.setOrderTask(taskToUpdate);
                            taskToUpdate.getTools().add(toolEntity);
                        });
                    }

                    // 3. Contenedores
                    if (taskDto.dumpsters() != null) {
                        taskToUpdate.getDumpsters().clear();
                        taskDto.dumpsters().forEach(dumpDto -> {
                            TaskDumpster dumpEntity = mapDumpsterToEntity(dumpDto, currentUser);
                            dumpEntity.setOrderTask(taskToUpdate);
                            taskToUpdate.getDumpsters().add(dumpEntity);
                        });
                    }
                }
            });

        }

        // ==========================================
        // NUEVA SECCIÓN: MANEJO DE FIRMAS EN EL UPDATE
        // ==========================================
        if (dto.signatures() != null) {
            // Opción recomendada: Limpiar firmas viejas para evitar duplicados o huérfanas
            if (order.getSignatures() != null) {
                LocalDateTime now = LocalDateTime.now();

                order.getSignatures().forEach(signature -> {
                    if (signature.getDeletedAt() == null) {
                        signature.setDeletedAt(now);
                    }
                });
            }

            List<OrderSignature> newSignatures = dto.signatures().stream().map(sigDto -> {
                OrderSignature signature = new OrderSignature();
                signature.setSignatureRole(sigDto.signatureRole());
                signature.setSignatureName(sigDto.signatureName());

                // 1. Guardamos el Base64 que viene en el UpdateDTO al disco del VPS
                String storedPath = saveSignatureToDisk(sigDto.signatureData());

                // 2. Seteamos la ruta física del archivo
                signature.setFilePath(storedPath);
                signature.setChangeOrder(order);
                signature.setCreatedBy(currentUser);
                return signature;
            }).toList();

            // 3. Asignamos las nuevas firmas procesadas a la orden
            order.getSignatures().addAll(newSignatures);
        }
        // ==========================================

        ChangeOrder savedOrder = repository.save(order);
        return mapToDto(savedOrder);
    }

    @Override
    @Transactional(readOnly = true)
    public ChangeOrderResponseDTO findById(Long id) {
        return repository.findById(id)
                .map(this::mapToDto) // Uso de Method Reference para limpiar el código
                .orElseThrow(() -> new EntityNotFoundException("Order not fount with id xf001: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChangeOrderResponseDTO> findByJobId(Long jobId) {
        return repository.findByJobId(jobId).stream()
                .map(this::mapToDto) // Uso de Method Reference para limpiar el código
                .toList();
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new EntityNotFoundException("ID not found.");
        }
        repository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChangeOrderResponseDTO> findAll() {
        return repository.findAll().stream()
                .map(this::mapToDto)
                .toList();
    }

    @Value("${application.upload.dir}")
    private String uploadDir;

    private String saveSignatureToDisk(String base64Image) {
        try {
            // 1. Limpiar el prefijo de Base64 si React lo envía completo (data:image/png;base64,...)
            String cleanBase64 = base64Image;
            if (base64Image.contains(",")) {
                cleanBase64 = base64Image.split(",")[1];
            }

            // 2. Decodificar los bytes de la imagen
            byte[] imageBytes = Base64.getDecoder().decode(cleanBase64);

            // 3. Definir la ruta del VPS (¡Usa variables de configuración en tu application.yml!)
            // Ejemplo local windows/mac o absoluto en linux del VPS: "/var/www/uploads/signatures/"
//            String uploadDir = "/var/www/uploads/signatures/";
//            String uploadDir = "C:/hmbrandt/uploads/signatures/";
//
//            File folder = new File(uploadDir);
//            if (!folder.exists()) {
//                folder.mkdirs(); // Crea la carpeta en el VPS si no existe
//            }
            Path directoryPath = Paths.get(uploadDir);
            if (!Files.exists(directoryPath)) {
                Files.createDirectories(directoryPath); // Crea las carpetas necesarias en C:/ o /var/
            }

            // 4. Crear un nombre de archivo único para evitar duplicados
            String fileName = UUID.randomUUID().toString() + ".png";
            Path targetFilePath = directoryPath.resolve(fileName);
//            File fileToSave = new File(folder, fileName);

            // 5. Escribir los bytes en el archivo físico
//            try (FileOutputStream fos = new FileOutputStream(fileToSave)) {
//                fos.write(imageBytes);
//            }
            Files.write(targetFilePath, imageBytes);

            // 6. Retornar el path relativo o el nombre que guardarás en la BD
            return "/uploads/signatures/" + fileName;

        } catch (IOException | IllegalArgumentException e) {
            throw new RuntimeException("Issue savin signature in file system: " + e.getMessage());
        }
    }

    private TaskEquipment mapEquipmentToEntity(TaskEquipmentResponseDto dto, String currentUser) {
        return TaskEquipment.builder()
                .id(dto.id())
                .equipmentName(dto.equipmentName())
                .quantity(dto.quantity())
                .createdBy(currentUser)
                .build();
    }

    private TaskTool mapToolToEntity(TaskToolResponseDto dto, String currentUser) {
        return TaskTool.builder()
                .id(dto.id())
                .toolName(dto.toolName())
                .quantity(dto.quantity())
                .createdBy(currentUser)
                .build();
    }

    private TaskDumpster mapDumpsterToEntity(TaskDumpsterResponseDto dto, String currentUser) {
        return TaskDumpster.builder()
                .id(dto.id())
                .materialType(dto.materialType())
                .dumpsterSize(dto.dumpsterSize())
                .quantity(dto.quantity())
                .createdBy(currentUser)
                .build();
    }

    private OrderTask mapTaskToEntity(OrderTaskResponseDto dto) {
        String currentUser = SecurityContextHolder.getContext().getAuthentication().getName();

        OrderTask task = new OrderTask();

        task.setId(dto.id());
        task.setTaskName(dto.taskName());
        task.setTaskDescription(dto.taskDescription());
        task.setForeman(dto.foreman());
        task.setLabor(dto.labor());
        task.setOther(dto.other());
        task.setTotalHours(dto.totalHours());
        task.setComments(dto.comments());
        if (dto.equipments() != null) {
            List<TaskEquipment> equipmentEntities = dto.equipments().stream()
                    .map(eqDto -> {
                        TaskEquipment eq = mapEquipmentToEntity(eqDto, currentUser);
                        eq.setOrderTask(task);
                        return eq;
                    })
                    .collect(Collectors.toList());

            task.setEquipments(equipmentEntities);
        }
        if (dto.tools() != null) {
            List<TaskTool> toolEntities = dto.tools().stream()
                    .map(dtoItem -> {
                        TaskTool item = mapToolToEntity(dtoItem, currentUser);
                        item.setOrderTask(task);
                        return item;
                    })
                    .collect(Collectors.toList());

            task.setTools(toolEntities);
        }
        if (dto.dumpsters() != null) {
            List<TaskDumpster> dumpsterEntities = dto.dumpsters().stream()
                    .map(dtoItem -> {
                        TaskDumpster item = mapDumpsterToEntity(dtoItem, currentUser);
                        item.setOrderTask(task);
                        return item;
                    })
                    .collect(Collectors.toList());

            task.setDumpsters(dumpsterEntities);
        }
        task.setUpdatedBy(currentUser);
        task.setUpdatedAt(LocalDateTime.now());

        return task;
    }

    static final BigDecimal MAX_ADJUSTMENT_PERCENT = BigDecimal.valueOf(100);
    static final int ADJUSTMENT_PERCENT_MAX_DECIMALS = 4;   // DECIMAL(7,4) en change_orders
    static final int ADJUSTMENT_LABEL_MAX_LENGTH = 50;      // VARCHAR(50) en change_orders

    /**
     * Valida el ajuste antes de tocar la BD: porcentaje entre 0 y 100 con hasta 4 decimales, y etiqueta de
     * hasta 50 caracteres. Un porcentaje null es válido (create → 0; update → se conserva el guardado).
     *
     * @param pathPrefix prefijo del campo en el body ("order." en el POST, "" en el PUT)
     * @throws ValidationException con todos los errores encontrados (→ 400)
     */
    static void validateAdjustment(String pathPrefix, BigDecimal percent, String label) {
        List<FieldErrorDetail> errors = adjustmentErrors(pathPrefix, percent, label);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }

    /** Mismas reglas que {@link #validateAdjustment}, pero devuelve los errores para acumularlos con otros. */
    static List<FieldErrorDetail> adjustmentErrors(String pathPrefix, BigDecimal percent, String label) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        if (percent != null) {
            if (percent.signum() < 0 || percent.compareTo(MAX_ADJUSTMENT_PERCENT) > 0) {
                errors.add(new FieldErrorDetail(pathPrefix + "adjustmentPercent",
                        "adjustmentPercent must be between 0 and 100"));
            } else if (percent.stripTrailingZeros().scale() > ADJUSTMENT_PERCENT_MAX_DECIMALS) {
                errors.add(new FieldErrorDetail(pathPrefix + "adjustmentPercent",
                        "adjustmentPercent must have at most " + ADJUSTMENT_PERCENT_MAX_DECIMALS + " decimals"));
            }
        }
        String normalizedLabel = normalizeLabel(label);
        if (normalizedLabel != null && normalizedLabel.length() > ADJUSTMENT_LABEL_MAX_LENGTH) {
            errors.add(new FieldErrorDetail(pathPrefix + "adjustmentLabel",
                    "adjustmentLabel must be at most " + ADJUSTMENT_LABEL_MAX_LENGTH + " characters"));
        }
        return errors;
    }

    /** Etiqueta del ajuste sin espacios sobrantes; vacía → null. */
    static String normalizeLabel(String label) {
        if (label == null || label.isBlank()) {
            return null;
        }
        return label.trim();
    }

    private ChangeOrderResponseDTO mapToDto(ChangeOrder entity) {
        return new ChangeOrderResponseDTO(
                entity.getId(),
                entity.getJobId(),
                entity.getEmployeeId(),
                entity.getOrderDate(),
                entity.getOrderNumber(),
                entity.getAmount(),
                entity.getAdjustmentPercent(),
                entity.getAdjustmentLabel(),
                entity.getOrderStatus(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getTasks()
                        .stream()
                        .filter(task -> task.getDeletedAt() == null) // excluye tareas con soft delete
                        .map(this::mapTaskToDto)
                        .collect(Collectors.toList()),
                entity.getSignatures()
                        .stream()
                        .map(this::mapSignatureToDto)
                        .collect(Collectors.toList())

        );
    }

    private OrderTaskResponseDto mapTaskToDto(OrderTask entity) {
        return new OrderTaskResponseDto(
                entity.getId(),
                entity.getTaskName(),
                entity.getTaskDescription(),
                entity.getForeman(),
                entity.getLabor(),
                entity.getOther(),
                entity.getTotalHours(),
                entity.getComments(),
                entity.getEquipmentComments(),
                entity.getToolComments(),
                entity.getDumpsterComments(),
                entity.getEquipments()
                        .stream()
                        .map(this::mapEquipmentToDto)
                        .collect(Collectors.toList()),
                entity.getTools()
                        .stream()
                        .map(this::mapToolToDto)
                        .collect(Collectors.toList()),
                entity.getDumpsters()
                        .stream()
                        .map(this::mapDumpsterToDto)
                        .collect(Collectors.toList())

        );
    }

    private TaskEquipmentResponseDto mapEquipmentToDto(TaskEquipment entity) {
        return new TaskEquipmentResponseDto(
                entity.getId(),
                entity.getEquipmentName(),
                entity.getQuantity()
        );
    }

    private TaskToolResponseDto mapToolToDto(TaskTool entity) {
        return new TaskToolResponseDto(
                entity.getId(),
                entity.getToolName(),
                entity.getQuantity()
        );
    }

    private TaskDumpsterResponseDto mapDumpsterToDto(TaskDumpster entity) {
        return new TaskDumpsterResponseDto(
                entity.getId(),
                entity.getMaterialType(),
                entity.getDumpsterSize(),
                entity.getQuantity()
        );
    }

    @Value("${application.base-url}") // http://localhost:8080 en PC, https://api-gateway-px44.onrender.com en VPS
    private String baseUrl;

    private OrderSignatureResponseDto mapSignatureToDto(OrderSignature entity) {
        String filePath = entity.getFilePath();
        String fullUrl = baseUrl;

        if (filePath != null) {
            if (filePath.startsWith("/") && baseUrl.endsWith("/")) {
                fullUrl = baseUrl + filePath.substring(1);
            } else if (!filePath.startsWith("/") && !baseUrl.endsWith("/")) {
                fullUrl = baseUrl + "/" + filePath;
            } else {
                fullUrl = baseUrl + filePath;
            }
        }

        return new OrderSignatureResponseDto(
                entity.getId(),
                entity.getSignatureRole(),
                fullUrl,
                entity.getSignatureName()
        );
    }

    private String messageFormat(
            ChangeOrder savedReport,
            String currentUser,
            JobDataDto job,
            String type
    ) {
        // 1. Switch Expression: Directo, limpio e inmutable
        var notificationContent = switch (type != null ? type : "") {
            case "NEW" -> new NotificationText(
                    "New Change Order",
                    "A new change order report has been generated in the system."
            );
            case "FINALIZED" -> new NotificationText(
                    "Change Order Finalized",
                    "Change order report has been finalized in the system."
            );
            default -> new NotificationText(
                    "Change Order Updated",
                    "Change order report has been updated in the system."
            );
        };

        return String.format("""
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8">
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; line-height: 1.6; color: #333333; background-color: #f4f6f8; margin: 0; padding: 20px; }
                    .container { max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 8px; overflow: hidden; box-shadow: 0 2px 8px rgba(0,0,0,0.05); border: 1px solid #e1e4e8; }
                    .header { background-color: #1e293b; color: #ffffff; padding: 24px; text-align: left; }
                    .header h2 { margin: 0; font-size: 20px; font-weight: 600; }
                    .content { padding: 24px; }
                    .badge { display: inline-block; background-color: #e0f2fe; color: #0369a1; font-weight: 600; font-size: 12px; padding: 4px 10px; border-radius: 12px; margin-bottom: 16px; }
                    .info-table { width: 100%%; border-collapse: collapse; margin-top: 12px; }
                    .info-table td { padding: 10px 0; border-bottom: 1px solid #edf2f7; font-size: 14px; }
                    .info-table td.label { font-weight: 600; color: #64748b; width: 40%%; }
                    .info-table td.value { color: #0f172a; text-align: right; }
                    .footer { background-color: #f8fafc; padding: 16px 24px; font-size: 12px; color: #94a3b8; text-align: center; border-top: 1px solid #edf2f7; }
                  </style>
                </head>
                <body>
                  <div class="container">
                    <div class="header">
                      <h2>%s</h2>
                    </div>
                    <div class="content">
                      <span class="badge">Job #%s</span>
                      <p style="margin-top:0;">%s</p>
                
                      <table class="info-table">
                        <tr>
                          <td class="label">Report ID</td>
                          <td class="value">#%d</td>
                        </tr>
                        <tr>
                          <td class="label">Job Number</td>
                          <td class="value">%s</td>
                        </tr>
                        <tr>
                          <td class="label">Job Name</td>
                          <td class="value">%s</td>
                        </tr>
                        <tr>
                          <td class="label">Order Date</td>
                          <td class="value">%s</td>
                        </tr>
                        <tr>
                          <td class="label">Created By</td>
                          <td class="value">%s</td>
                        </tr>
                      </table>
                    </div>
                    <div class="footer">
                      HMBrandt System • Automated Notification
                    </div>
                  </div>
                </body>
                </html>
                """,
                notificationContent.title(),   // 1: %s -> Header H2
                job.number(),                  // 2: %s -> Badge
                notificationContent.message(), // 3: %s -> Mensaje <p>
                savedReport.getId(),           // 4: %d -> Report ID
                job.number(),                  // 5: %s -> Job Number
                job.name(),                    // 6: %s -> Job Name
                savedReport.getOrderDate(),   // 7: %s -> Order Date
                currentUser                    // 8: %s -> Created By
        );
    }
    private record NotificationText(String title, String message) {}
}
