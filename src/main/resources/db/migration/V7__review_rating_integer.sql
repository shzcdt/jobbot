-- V7: rating SMALLINT -> INTEGER (Hibernate ждёт INTEGER для int-поля ReviewEntity;
-- поймано schema-validation на реальном PostgreSQL при первом локальном запуске)
ALTER TABLE reviews ALTER COLUMN rating TYPE INTEGER;
