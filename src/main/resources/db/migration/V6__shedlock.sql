-- V6: таблица блокировок ShedLock (net.javacrumbs.shedlock:shedlock-provider-jdbc-template).
-- Гарантирует, что таймаут-джоба выполняется ровно один раз при нескольких инстансах.
CREATE TABLE shedlock
(
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMP    NOT NULL,
    locked_at  TIMESTAMP    NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    PRIMARY KEY (name)
);
