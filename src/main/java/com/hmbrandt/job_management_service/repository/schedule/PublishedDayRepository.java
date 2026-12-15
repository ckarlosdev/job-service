package com.hmbrandt.job_management_service.repository.schedule;

import com.hmbrandt.job_management_service.entity.schedule.PublishedDay;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Acceso JDBC a {@code published_days}.
 *
 * <p>published_at es TIMESTAMP: MySQL lo devuelve convertido a la zona de la sesión, que no
 * controlamos. UNIX_TIMESTAMP(columna TIMESTAMP) devuelve el valor interno (segundos UTC) sin
 * conversión, así publishedAt sale en UTC sin depender de la zona de la sesión ni de las tablas
 * de zonas horarias de MySQL (que CONVERT_TZ necesita con zonas con nombre).
 */
@Repository
@RequiredArgsConstructor
public class PublishedDayRepository {

    private static final String SELECT_COLUMNS = """
            SELECT published_date,
                   UNIX_TIMESTAMP(published_at) AS published_at_epoch,
                   published_by
            FROM published_days
            """;

    private static final RowMapper<PublishedDay> ROW_MAPPER = (rs, rowNum) -> new PublishedDay(
            rs.getObject("published_date", LocalDate.class),
            Instant.ofEpochSecond(rs.getLong("published_at_epoch")),
            rs.getString("published_by")
    );

    private final NamedParameterJdbcTemplate jdbc;

    /** Días publicados entre from y to, ambos incluidos, ordenados por fecha. */
    public List<PublishedDay> findBetween(LocalDate from, LocalDate to) {
        return jdbc.query(
                SELECT_COLUMNS + " WHERE published_date BETWEEN :from AND :to ORDER BY published_date",
                new MapSqlParameterSource().addValue("from", from).addValue("to", to),
                ROW_MAPPER
        );
    }

    public Optional<PublishedDay> findByDate(LocalDate date) {
        return jdbc.query(
                SELECT_COLUMNS + " WHERE published_date = :date",
                Map.of("date", date),
                ROW_MAPPER
        ).stream().findFirst();
    }

    /**
     * Publica el día si aún no lo está. Si ya existe no hace nada (conserva publishedAt y publishedBy
     * originales). Devuelve 1 si insertó, 0 si ya estaba publicado.
     */
    public int insertIgnore(LocalDate date, String publishedBy) {
        return jdbc.update(
                "INSERT IGNORE INTO published_days (published_date, published_by) VALUES (:date, :publishedBy)",
                new MapSqlParameterSource().addValue("date", date).addValue("publishedBy", publishedBy)
        );
    }

    /** Devuelve 1 si borró, 0 si el día no estaba publicado. */
    public int deleteByDate(LocalDate date) {
        return jdbc.update("DELETE FROM published_days WHERE published_date = :date", Map.of("date", date));
    }
}
