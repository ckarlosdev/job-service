package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.dto.schedule.CopySchedulesRequest;
import com.hmbrandt.job_management_service.dto.schedule.ScheduleResponse;
import com.hmbrandt.job_management_service.entity.schedule.JobSchedule;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.repository.schedule.JobScheduleEmployeeRepository;
import com.hmbrandt.job_management_service.repository.schedule.JobScheduleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobScheduleServiceTest {

    private static final LocalDate TARGET = LocalDate.of(2026, 11, 3);

    @Mock
    private JobScheduleRepository repository;

    @Mock
    private JobScheduleEmployeeRepository scheduleEmployeeRepository;

    @InjectMocks
    private JobScheduleService service;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void copySchedules_copiesToTargetDateOrderedByOriginalStartTime() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("Demo User", null, AuthorityUtils.NO_AUTHORITIES));
        JobSchedule late = original(101L, 7, "07:00", "Llevar escalera", 3, 5);
        JobSchedule early = original(102L, 13, "06:30", null, 3);
        when(repository.findWithEmployeesByIdIn(anyCollection())).thenReturn(List.of(late, early));
        stubSaveAllAssigningIds(501L);

        List<ScheduleResponse> result = service.copySchedules(
                new CopySchedulesRequest(List.of(101L, 102L), "2026-11-03"));

        assertThat(result).extracting(ScheduleResponse::id).containsExactly(501L, 502L);
        assertThat(result).extracting(ScheduleResponse::jobId).containsExactly(13, 7);
        assertThat(result).extracting(ScheduleResponse::date).containsOnly(TARGET);
        assertThat(result).extracting(ScheduleResponse::startTime)
                .containsExactly(LocalTime.of(6, 30), LocalTime.of(7, 0));
        assertThat(result.get(0).employeeIds()).containsExactly(3);
        assertThat(result.get(1).employeeIds()).containsExactlyInAnyOrder(3, 5);
        assertThat(result.get(0).scheduleComment()).isNull();
        assertThat(result.get(1).scheduleComment()).isNull();

        List<JobSchedule> saved = captureSaved();
        assertThat(saved).extracting(JobSchedule::getCreatedBy).containsOnly("Demo User");
        // Las copias no comparten la colección de empleados con los originales
        assertThat(saved.get(1).getEmployeeIds()).isNotSameAs(late.getEmployeeIds());
        // Los originales no se tocan
        assertThat(late.getScheduledDate()).isEqualTo(LocalDate.of(2026, 10, 27));
        assertThat(late.getScheduleComment()).isEqualTo("Llevar escalera");
    }

    @Test
    void copySchedules_sameStartTime_tieBreaksByOriginalId() {
        JobSchedule second = original(200L, 2, "08:00", null);
        JobSchedule first = original(150L, 1, "08:00", null);
        when(repository.findWithEmployeesByIdIn(anyCollection())).thenReturn(List.of(second, first));
        stubSaveAllAssigningIds(1L);

        List<ScheduleResponse> result = service.copySchedules(
                new CopySchedulesRequest(List.of(200L, 150L), "2026-11-03"));

        assertThat(result).extracting(ScheduleResponse::jobId).containsExactly(1, 2);
    }

    @Test
    void copySchedules_duplicatedIds_copiesEachOriginalOnce() {
        when(repository.findWithEmployeesByIdIn(Set.of(101L))).thenReturn(List.of(original(101L, 7, "07:00", null)));
        stubSaveAllAssigningIds(501L);

        List<ScheduleResponse> result = service.copySchedules(
                new CopySchedulesRequest(List.of(101L, 101L), "2026-11-03"));

        assertThat(result).hasSize(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void copySchedules_missingOrEmptyIds_throws422(List<Long> ids) {
        assertThatThrownBy(() -> service.copySchedules(new CopySchedulesRequest(ids, "2026-11-03")))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("jobSchedulesIds");
        verifyNoInteractions(repository);
    }

    @Test
    void copySchedules_nullRequest_throws422() {
        assertThatThrownBy(() -> service.copySchedules(null))
                .isInstanceOf(UnprocessableEntityException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void copySchedules_nullIdInList_throws422() {
        assertThatThrownBy(() -> service.copySchedules(
                new CopySchedulesRequest(Arrays.asList(101L, null), "2026-11-03")))
                .isInstanceOf(UnprocessableEntityException.class);
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "abc", "2026-13-40", "03/11/2026"})
    void copySchedules_missingOrInvalidDate_throws422(String date) {
        assertThatThrownBy(() -> service.copySchedules(new CopySchedulesRequest(List.of(101L), date)))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("'date'");
        verifyNoInteractions(repository);
    }

    @Test
    void copySchedules_someScheduleNotFound_throws422AndSavesNothing() {
        when(repository.findWithEmployeesByIdIn(anyCollection()))
                .thenReturn(List.of(original(101L, 7, "07:00", null)));

        assertThatThrownBy(() -> service.copySchedules(
                new CopySchedulesRequest(List.of(101L, 999L), "2026-11-03")))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("999");
        verify(repository, never()).saveAll(any());
        verify(repository, never()).save(any());
    }

    private JobSchedule original(Long id, Integer jobId, String startTime, String comment, Integer... employees) {
        return JobSchedule.builder()
                .id(id)
                .jobId(jobId)
                .scheduledDate(LocalDate.of(2026, 10, 27))
                .startTime(LocalTime.parse(startTime))
                .scheduleComment(comment)
                .createdBy("original-user")
                .employeeIds(new HashSet<>(List.of(employees)))
                .build();
    }

    // Simula el INSERT: asigna ids consecutivos y devuelve las mismas entidades en el mismo orden
    private void stubSaveAllAssigningIds(long firstId) {
        AtomicLong nextId = new AtomicLong(firstId);
        when(repository.saveAll(anyList())).thenAnswer(invocation -> {
            List<JobSchedule> entities = new ArrayList<>(invocation.getArgument(0));
            entities.forEach(entity -> entity.setId(nextId.getAndIncrement()));
            return entities;
        });
    }

    @SuppressWarnings("unchecked")
    private List<JobSchedule> captureSaved() {
        ArgumentCaptor<List<JobSchedule>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(captor.capture());
        return captor.getValue();
    }
}
