package de.focusshift.zeiterfassung.companyvacation;

import jakarta.transaction.Transactional;
import org.springframework.data.repository.CrudRepository;

import java.time.Instant;
import java.util.List;

interface CompanyVacationRepository extends CrudRepository<CompanyVacationEntity, String> {

    /**
     * Finds all absences of intersection with interval from and toExclusive-1
     */
    List<CompanyVacationEntity> findAllByStartDateLessThanAndEndDateGreaterThanEqual(
        Instant toExclusive, Instant from
    );

    /**
     * Deletes the company vacations of the source id starting at {@code startDate} or later. urlaubsverwaltung
     * publishes the current and the next year, the years before are kept.
     */
    @Transactional
    long deleteBySourceIdAndStartDateGreaterThanEqual(String sourceId, Instant startDate);
}
