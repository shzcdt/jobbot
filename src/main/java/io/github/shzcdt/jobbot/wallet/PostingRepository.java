package io.github.shzcdt.jobbot.wallet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostingRepository extends JpaRepository<PostingEntity, Long> {

    @Query("SELECT p FROM PostingEntity p WHERE p.entry.id = :entryId")
    List<PostingEntity> findByEntryId(@Param("entryId") Long entryId);
}
