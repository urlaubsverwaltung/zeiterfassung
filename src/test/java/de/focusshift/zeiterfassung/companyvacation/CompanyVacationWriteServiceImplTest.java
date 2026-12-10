package de.focusshift.zeiterfassung.companyvacation;

import de.focusshift.zeiterfassung.user.UserSettingsProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.ZoneId;

import static de.focusshift.zeiterfassung.companyvacation.DayLength.FULL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompanyVacationWriteServiceImplTest {

    private CompanyVacationWriteServiceImpl sut;

    @Captor
    private ArgumentCaptor<CompanyVacationEntity> argumentCaptor;

    @Mock
    private CompanyVacationRepository companyVacationRepository;

    @Mock
    private UserSettingsProvider userSettingsProvider;

    @BeforeEach
    void setUp() {
        when(userSettingsProvider.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));
        sut = new CompanyVacationWriteServiceImpl(companyVacationRepository, userSettingsProvider);
    }

    @Nested
    class AddOrUpdateCompanyVacation {

        @Test
        void ensureAddOrUpdateCompanyVacationReplacesTheOneOfTheYear() {

            final Instant createdAt = Instant.parse("2018-12-05T00:00:00.00Z");

            // the next run of closed days of the year, over the new year: 27 December to 2 January in Berlin
            final Instant startDate = Instant.parse("2018-12-26T23:00:00.00Z");
            final Instant endDate = Instant.parse("2019-01-01T23:00:00.00Z");
            final CompanyVacationWrite companyVacationWrite = new CompanyVacationWrite("sourceId", startDate, endDate, FULL);

            when(companyVacationRepository.save(any(CompanyVacationEntity.class))).thenAnswer(returnsFirstArg());

            sut.addOrUpdateCompanyVacation(createdAt, companyVacationWrite);

            final InOrder inOrder = inOrder(companyVacationRepository);
            // 2018 in Berlin
            inOrder.verify(companyVacationRepository).deleteBySourceIdAndStartDateGreaterThanEqualAndStartDateLessThan("sourceId",
                Instant.parse("2017-12-31T23:00:00.00Z"), Instant.parse("2018-12-31T23:00:00.00Z"));
            inOrder.verify(companyVacationRepository).save(argumentCaptor.capture());

            assertThat(argumentCaptor.getValue()).satisfies(actual -> {
                assertThat(actual.getId()).isNull();
                assertThat(actual.getSourceId()).isEqualTo("sourceId");
                assertThat(actual.getStartDate()).isEqualTo(startDate);
                assertThat(actual.getEndDate()).isEqualTo(endDate);
                assertThat(actual.getDayLength()).isEqualTo(FULL);
            });
        }

        @Test
        void ensureAddOrUpdateCompanyVacationReplacesTheDaysFromNewYearPublishedAgainDuringTheYear() {

            final Instant createdAt = Instant.parse("2027-03-01T10:00:00.00Z");

            // 1 to 6 January 2027 in Berlin, the start is in 2026 in UTC
            final Instant startDate = Instant.parse("2026-12-31T23:00:00.00Z");
            final Instant endDate = Instant.parse("2027-01-05T23:00:00.00Z");
            final CompanyVacationWrite companyVacationWrite = new CompanyVacationWrite("sourceId-new-year", startDate, endDate, FULL);

            when(companyVacationRepository.save(any(CompanyVacationEntity.class))).thenAnswer(returnsFirstArg());

            sut.addOrUpdateCompanyVacation(createdAt, companyVacationWrite);

            verify(companyVacationRepository).deleteBySourceIdAndStartDateGreaterThanEqualAndStartDateLessThan("sourceId-new-year",
                startDate, Instant.parse("2027-12-31T23:00:00.00Z"));
        }
    }

    @Nested
    class DeleteCompanyVacation {

        @Test
        void ensureToDeleteCompanyVacationBySourceIdAndCorrectYear() {
            final Instant createdAt = Instant.parse("2025-07-29T22:00:00.000Z");
            final String sourceId = "sourceId";
            sut.deleteCompanyVacation(createdAt, sourceId);
            verify(companyVacationRepository).deleteBySourceIdAndStartDateGreaterThanEqualAndStartDateLessThan(sourceId,
                Instant.parse("2024-12-31T23:00:00.000Z"), Instant.parse("2025-12-31T23:00:00.000Z"));
        }
    }
}
