package de.focusshift.zeiterfassung.companyvacation;

import de.focusshift.zeiterfassung.user.UserSettingsProvider;
import org.slf4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

@Service
class CompanyVacationWriteServiceImpl implements CompanyVacationWriteService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final CompanyVacationRepository repository;
    private final UserSettingsProvider userSettingsProvider;

    CompanyVacationWriteServiceImpl(CompanyVacationRepository repository, UserSettingsProvider userSettingsProvider) {
        this.repository = repository;
        this.userSettingsProvider = userSettingsProvider;
    }

    @Override
    @Transactional
    public void addOrUpdateCompanyVacation(Instant createdAt, CompanyVacationWrite companyVacation) {
        // urlaubsverwaltung publishes the next run of closed days of the year with the same sourceId, which replaces
        // the previous one. Replacing also removes copies of a run over the new year that were stored more than once.
        deleteStartingInYearOf(createdAt, companyVacation.sourceId());

        final CompanyVacationEntity entity = new CompanyVacationEntity();
        entity.setSourceId(companyVacation.sourceId());
        entity.setStartDate(companyVacation.startDate());
        entity.setEndDate(companyVacation.endDate());
        entity.setDayLength(companyVacation.dayLength());

        final CompanyVacationEntity savedCompanyVacation = repository.save(entity);
        LOG.info("successfully saved company vacation in database. sourceId={}", savedCompanyVacation.getSourceId());
    }

    @Override
    public void deleteCompanyVacation(Instant createdAt, String sourceId) {
        final boolean deleted = deleteStartingInYearOf(createdAt, sourceId) > 0;

        if (deleted) {
            LOG.info("successfully deleted company vacation. sourceId={}", sourceId);
        } else {
            LOG.info("did not delete company vacation. sourceId={}", sourceId);
        }
    }

    /**
     * The year in the zone of the closed days, not of the database: 1 January is stored as 31 December 23:00 UTC.
     */
    private long deleteStartingInYearOf(Instant createdAt, String sourceId) {
        final ZoneId zoneId = userSettingsProvider.zoneId();
        final Year year = Year.from(createdAt.atZone(zoneId));
        final Instant from = year.atDay(1).atStartOfDay(zoneId).toInstant();
        final Instant toExclusive = year.plusYears(1).atDay(1).atStartOfDay(zoneId).toInstant();
        return repository.deleteBySourceIdAndStartDateGreaterThanEqualAndStartDateLessThan(sourceId, from, toExclusive);
    }
}
