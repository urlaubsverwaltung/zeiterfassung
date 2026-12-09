package de.focusshift.zeiterfassung.companyvacation;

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


    @BeforeEach
    void setUp() {
        sut = new CompanyVacationWriteServiceImpl(companyVacationRepository);
    }

    @Nested
    class AddOrUpdateCompanyVacation {

        @Test
        void ensureAddOrUpdateCompanyVacationReplacesTheOneOfTheYear() {

            final Instant createdAt = Instant.parse("2018-12-05T00:00:00.00Z");

            // the next run of closed days of the year, over the new year
            final Instant startDate = Instant.parse("2018-12-27T00:00:00.00Z");
            final Instant endDate = Instant.parse("2019-01-02T00:00:00.00Z");
            final CompanyVacationWrite companyVacationWrite = new CompanyVacationWrite("sourceId", startDate, endDate, FULL);

            when(companyVacationRepository.save(any(CompanyVacationEntity.class))).thenAnswer(returnsFirstArg());

            sut.addOrUpdateCompanyVacation(createdAt, companyVacationWrite);

            final InOrder inOrder = inOrder(companyVacationRepository);
            inOrder.verify(companyVacationRepository).deleteBySourceIdAndStartInSameYearAsCreatedAt("sourceId", createdAt);
            inOrder.verify(companyVacationRepository).save(argumentCaptor.capture());

            assertThat(argumentCaptor.getValue()).satisfies(actual -> {
                assertThat(actual.getId()).isNull();
                assertThat(actual.getSourceId()).isEqualTo("sourceId");
                assertThat(actual.getStartDate()).isEqualTo(startDate);
                assertThat(actual.getEndDate()).isEqualTo(endDate);
                assertThat(actual.getDayLength()).isEqualTo(FULL);
            });
        }
    }

    @Nested
    class DeleteCompanyVacation {

        @Test
        void ensureToDeleteCompanyVacationBySourceIdAndCorrectYear() {
            final Instant createdAt = Instant.parse("2025-07-29T22:00:00.000Z");
            final String sourceId = "sourceId";
            sut.deleteCompanyVacation(createdAt, sourceId);
            verify(companyVacationRepository).deleteBySourceIdAndStartInSameYearAsCreatedAt(sourceId, createdAt);
        }
    }
}
