package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.dto.schedule.CopySchedulesRequest;
import com.hmbrandt.job_management_service.dto.schedule.CreateScheduleRequest;
import com.hmbrandt.job_management_service.dto.schedule.MoveEmployeeRequest;
import com.hmbrandt.job_management_service.dto.schedule.PatchScheduleRequest;
import com.hmbrandt.job_management_service.dto.schedule.ScheduleResponse;
import com.hmbrandt.job_management_service.entity.schedule.JobSchedule;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.repository.schedule.JobScheduleEmployeeRepository;
import com.hmbrandt.job_management_service.repository.schedule.JobScheduleRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class JobScheduleService {
    private final JobScheduleRepository repository;
    private final JobScheduleEmployeeRepository scheduleEmployeeRepository;

    // 1. Arrastrar del catálogo a un día
    @Transactional
    public ScheduleResponse createSchedule(CreateScheduleRequest request) {

        String userName = getUser();

        JobSchedule schedule = JobSchedule.builder()
                .jobId(request.jobId())
                .scheduledDate(request.date())
                .startTime(request.startTime())
                .scheduleComment(request.scheduleComment())
                .createdBy(userName)
                .employeeIds(request.employeeIds() != null
                        ? new HashSet<>(request.employeeIds())
                        : new HashSet<>())
                .build();

        return toResponse(repository.save(schedule));
    }

    // 2 y 3. Mover tarjeta a otro día y/o cambiar la hora (Actualización parcial)
    @Transactional
    public ScheduleResponse patchSchedule(Long id, PatchScheduleRequest request) {
        JobSchedule schedule = findOrThrow(id);

        if (request.date() != null) {
            schedule.setScheduledDate(request.date());
        }
        if (request.startTime() != null) {
            schedule.setStartTime(request.startTime());
        }
        if (request.scheduleComment() != null) {
            schedule.setScheduleComment(request.scheduleComment());
        }

        return toResponse(repository.save(schedule));
    }

    // 4. Quitar tarjeta (soltar sobre el catálogo)
    @Transactional
    public void deleteSchedule(Long id) {
        int updated = repository.softDeleteById(id);
        if (updated == 0) {
            throw new EntityNotFoundException("Schedule not found with ID: " + id);
        }
        scheduleEmployeeRepository.softDeleteByJobScheduleId(id);
    }

    // 5. Asignar o quitar empleados (reemplaza el conjunto completo)
    @Transactional
    public ScheduleResponse updateEmployees(Long id, Set<Integer> employeeIds) {
        JobSchedule schedule = findOrThrow(id);

        schedule.getEmployeeIds().clear();
        if (employeeIds != null) {
            schedule.getEmployeeIds().addAll(employeeIds);
        }

        return toResponse(repository.save(schedule));
    }

    // 6. Mover empleado entre dos tarjetas en una sola transacción atómica
    @Transactional
    public List<ScheduleResponse> moveEmployeeBetweenSchedules(MoveEmployeeRequest request) {
        if (request.sourceScheduleId().equals(request.targetScheduleId())) {
            throw new IllegalArgumentException("The source card and the destination card cannot be the same.");
        }

        JobSchedule source = findOrThrow(request.sourceScheduleId());
        JobSchedule target = findOrThrow(request.targetScheduleId());

        source.getEmployeeIds().remove(request.employeeId());
        target.getEmployeeIds().add(request.employeeId());

        repository.save(source);
        repository.save(target);

        return List.of(toResponse(source), toResponse(target));
    }

    // 7. Copiar programaciones a otra fecha (todo o nada: se valida todo antes de guardar)
    @Transactional
    public List<ScheduleResponse> copySchedules(CopySchedulesRequest request) {
        if (request == null || request.jobSchedulesIds() == null || request.jobSchedulesIds().isEmpty()) {
            throw new UnprocessableEntityException("jobSchedulesIds es obligatorio y no puede estar vacío.");
        }
        if (request.jobSchedulesIds().stream().anyMatch(Objects::isNull)) {
            throw new UnprocessableEntityException("jobSchedulesIds no puede contener valores nulos.");
        }

        LocalDate targetDate = parseDateOr422(request.date(), "date");

        // Ids repetidos: cada original se copia una sola vez
        Set<Long> ids = new LinkedHashSet<>(request.jobSchedulesIds());
        List<JobSchedule> originals = repository.findWithEmployeesByIdIn(ids);

        if (originals.size() != ids.size()) {
            Set<Long> found = originals.stream().map(JobSchedule::getId).collect(Collectors.toSet());
            List<Long> missing = ids.stream().filter(id -> !found.contains(id)).toList();
            throw new UnprocessableEntityException("Programaciones no encontradas: " + missing);
        }

        String userName = getUser();

        List<JobSchedule> copies = originals.stream()
                .sorted(Comparator.comparing(JobSchedule::getStartTime).thenComparing(JobSchedule::getId))
                .map(original -> JobSchedule.builder()
                        .jobId(original.getJobId())
                        .scheduledDate(targetDate)
                        .startTime(original.getStartTime())
                        .scheduleComment(original.getScheduleComment())
                        .createdBy(userName)
                        .employeeIds(new HashSet<>(original.getEmployeeIds()))
                        .build())
                .toList();

        return repository.saveAll(copies).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ScheduleResponse> getSchedulesByDateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("The 'from' date cannot be later than the 'to' date.");
        }

        return repository
                .findByScheduledDateBetweenOrderByScheduledDateAscStartTimeAsc(from, to)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private JobSchedule findOrThrow(Long id) {
        return repository.findWithEmployeesById(id)
                .orElseThrow(() -> new EntityNotFoundException("Schedule not found id: " + id));
    }

    private LocalDate parseDateOr422(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new UnprocessableEntityException("El campo '" + fieldName + "' es obligatorio.");
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new UnprocessableEntityException("Formato de fecha inválido en '" + fieldName + "'. Use YYYY-MM-DD.");
        }
    }

    private ScheduleResponse toResponse(JobSchedule entity) {
        return new ScheduleResponse(
                entity.getId(),
                entity.getJobId(),
                entity.getScheduledDate(),
                entity.getStartTime(),
                entity.getScheduleComment(),
                Set.copyOf(entity.getEmployeeIds()),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private String getUser(){
        String currentUser = "SYSTEM_FALLBACK";

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            currentUser = authentication.getName();
        } else {
            System.out.println(">>> ALERT: no authenticated or context NULL");
        }

        return currentUser;
    }


}
