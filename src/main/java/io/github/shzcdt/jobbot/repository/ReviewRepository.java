package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.ReviewEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<ReviewEntity, Long> {

    Optional<ReviewEntity> findByOrderIdAndAuthorId(Long orderId, Long authorId);

    /** Рейтинг v1 = AVG по цели (ADR-0005 п.8); денормализация — future work. */
    @Query("SELECT COALESCE(AVG(r.rating), 0) FROM ReviewEntity r WHERE r.target.id = :targetId")
    Double averageRating(@Param("targetId") Long targetId);

    @Query("SELECT COUNT(r) FROM ReviewEntity r WHERE r.target.id = :targetId")
    long countByTargetId(@Param("targetId") Long targetId);
}
