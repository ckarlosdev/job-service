-- =====================================================================
-- change_orders: porcentaje de ajuste (tax, overhead, etc.) sobre el subtotal
-- Requiere MySQL 8.0.16 o superior para que la CHECK se aplique.
-- Desplegar ANTES que el código: la columna tiene DEFAULT, el código actual sigue funcionando.
-- =====================================================================

-- 1) Verificación previa (y respaldo de la tabla antes de correr el ALTER)
SELECT VERSION();
SELECT COUNT(*) FROM change_orders;

-- 2) Columnas nuevas
--    En MySQL 8 agregar columnas con DEFAULT es INSTANT/INPLACE: no bloquea la tabla.
ALTER TABLE change_orders
    ADD COLUMN adjustment_percent DECIMAL(7,4) NOT NULL DEFAULT 0.0000
        COMMENT 'Porcentaje aplicado al subtotal de costos, en puntos: 8.2500 = 8.25%. amount = subtotal + ajuste'
        AFTER amount,
    ADD COLUMN adjustment_label VARCHAR(50) NULL
        COMMENT 'Concepto del ajuste, p. ej. Sales Tax, Overhead'
        AFTER adjustment_percent,
    ADD CONSTRAINT chk_change_orders_adjustment_percent
        CHECK (adjustment_percent >= 0 AND adjustment_percent <= 100);

-- 3) Verificación
SHOW CREATE TABLE change_orders;
SELECT COUNT(*) FROM change_orders WHERE adjustment_percent <> 0;  -- debe ser 0

-- Rollback (solo si hace falta deshacerlo)
-- ALTER TABLE change_orders
--     DROP CHECK chk_change_orders_adjustment_percent,
--     DROP COLUMN adjustment_label,
--     DROP COLUMN adjustment_percent;
