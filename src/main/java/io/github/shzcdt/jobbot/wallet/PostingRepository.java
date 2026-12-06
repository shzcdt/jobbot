package io.github.shzcdt.jobbot.wallet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostingRepository extends JpaRepository<PostingEntity, Long> {

    List<PostingEntity> findByEntryId(Long entryId);
}
