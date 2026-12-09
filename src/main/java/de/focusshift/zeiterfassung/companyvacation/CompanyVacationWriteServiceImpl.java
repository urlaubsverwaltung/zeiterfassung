package de.focusshift.zeiterfassung.companyvacation;

import org.slf4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

@Service
class CompanyVacationWriteServiceImpl implements CompanyVacationWriteService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final CompanyVacationRepository repository;

    CompanyVacationWriteServiceImpl(CompanyVacationRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void addOrUpdateCompanyVacation(Instant createdAt, CompanyVacationWrite companyVacation) {
        // urlaubsverwaltung publishes the next run of closed days of the year with the same sourceId, which replaces
        // the previous one. Replacing also removes copies of a run over the new year that were stored more than once.
        repository.deleteBySourceIdAndStartInSameYearAsCreatedAt(companyVacation.sourceId(), createdAt);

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
        final boolean deleted = repository.deleteBySourceIdAndStartInSameYearAsCreatedAt(sourceId, createdAt) > 0;

        if (deleted) {
            LOG.info("successfully deleted company vacation. sourceId={}", sourceId);
        } else {
            LOG.info("did not delete company vacation. sourceId={}", sourceId);
        }
    }
}
