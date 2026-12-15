package de.focusshift.zeiterfassung.timeclock;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface TimeClockRepository extends CrudRepository<TimeClockEntity, Long> {

    Optional<TimeClockEntity> findByOwnerAndStoppedAtIsNull(String owner);

    List<TimeClockEntity> findAllByOwnerOrderByIdAsc(String owner);

    /**
     * Stops the time clock only if it is still running.
     *
     * @return 1 when the time clock has been stopped, 0 when it has been stopped already (e.g. by a concurrent request)
     */
    @Modifying
    @Transactional
    @Query("UPDATE TimeClockEntity c SET c.stoppedAt = :stoppedAt, c.stoppedAtZoneId = :stoppedAtZoneId WHERE c.id = :id AND c.stoppedAt IS NULL")
    int stopIfRunning(Long id, Instant stoppedAt, String stoppedAtZoneId);
}
