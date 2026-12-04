package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.ExecutorProfileEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExecutorProfileRepository extends JpaRepository<ExecutorProfileEntity, Long> {

    Optional<ExecutorProfileEntity> findByExecutorId(Long executorId);
}
