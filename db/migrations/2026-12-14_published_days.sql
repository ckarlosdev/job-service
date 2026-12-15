-- =====================================================================
-- published_days: días del schedule publicados.
-- Endpoints: GET/PUT/DELETE /api/v2/job-management/published-days
-- =====================================================================

CREATE TABLE published_days (
  published_date DATE         NOT NULL,
  published_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  published_by   VARCHAR(255) NOT NULL,
  PRIMARY KEY (published_date)
);

-- Rollback
-- DROP TABLE published_days;
