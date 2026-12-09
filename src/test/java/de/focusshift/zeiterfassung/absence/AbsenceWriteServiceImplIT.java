package de.focusshift.zeiterfassung.absence;

import de.focusshift.zeiterfassung.SingleTenantTestContainersBase;
import de.focusshift.zeiterfassung.tenancy.tenant.TenantContextHolder;
import de.focusshift.zeiterfassung.tenancy.tenant.TenantId;
import de.focusshift.zeiterfassung.tenancy.user.EMailAddress;
import de.focusshift.zeiterfassung.tenancy.user.TenantUserService;
import de.focusshift.zeiterfassung.user.UserId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static de.focusshift.zeiterfassung.absence.AbsenceTypeCategory.HOLIDAY;
import static de.focusshift.zeiterfassung.absence.AbsenceTypeCategory.SICK;
import static de.focusshift.zeiterfassung.security.SecurityRole.ZEITERFASSUNG_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@Transactional
class AbsenceWriteServiceImplIT extends SingleTenantTestContainersBase {

    @Autowired
    private AbsenceWriteServiceImpl sut;

    @Autowired
    private AbsenceRepository repository;

    @Autowired
    private TenantUserService tenantUserService;

    @MockitoBean
    private TenantContextHolder tenantContextHolder;

    @Test
    void ensureUpdateAbsenceUpdatesChangedAbsenceType() {

        final Instant startDate = Instant.now();
        final Instant endDate = Instant.now();
        final UserId userId = new UserId("user-id");

        when(tenantContextHolder.getCurrentTenantId()).thenReturn(Optional.of(new TenantId("default")));

        // an absence can only be stored for a person known to zeiterfassung
        tenantUserService.createNewUser("user-id", "Bruce", "Wayne", new EMailAddress("bruce@example.org"), List.of(ZEITERFASSUNG_USER));

        sut.addAbsence(new AbsenceWrite(42L, userId, startDate, endDate, DayLength.FULL, null, HOLIDAY, new AbsenceTypeSourceId(1L)));
        sut.updateAbsence(new AbsenceWrite(42L, userId, startDate, endDate, DayLength.FULL, null, AbsenceTypeCategory.OTHER, new AbsenceTypeSourceId(2L)));

        final Optional<AbsenceWriteEntity> actual = repository.findBySourceIdAndType_CategoryIn(42L, List.of(AbsenceTypeCategory.OTHER));
        assertThat(actual).hasValueSatisfying(actualAbsence -> {
            assertThat(actualAbsence.getSourceId()).isEqualTo(42L);
            assertThat(actualAbsence.getUserId()).isEqualTo("user-id");
            assertThat(actualAbsence.getDayLength()).isEqualTo(DayLength.FULL);
            assertThat(actualAbsence.getStartDate()).isEqualTo(startDate);
            assertThat(actualAbsence.getEndDate()).isEqualTo(endDate);
            assertThat(actualAbsence.getType().getSourceId()).isEqualTo(2L);
            assertThat(actualAbsence.getType().getCategory()).isEqualTo(AbsenceTypeCategory.OTHER);
        });
    }

    @Test
    void ensureSickNoteAndApplicationWithSameSourceIdAreKeptApart() {

        final Instant startDate = Instant.parse("2026-12-07T00:00:00Z");
        final Instant endDate = Instant.parse("2026-12-08T00:00:00Z");
        final UserId batman = new UserId("batman");
        final UserId robin = new UserId("robin");

        when(tenantContextHolder.getCurrentTenantId()).thenReturn(Optional.of(new TenantId("default")));
        tenantUserService.createNewUser("batman", "Bruce", "Wayne", new EMailAddress("bruce@example.org"), List.of(ZEITERFASSUNG_USER));
        tenantUserService.createNewUser("robin", "Dick", "Grayson", new EMailAddress("dick@example.org"), List.of(ZEITERFASSUNG_USER));

        // urlaubsverwaltung numbers applications and sick notes independently
        sut.addAbsence(new AbsenceWrite(42L, batman, startDate, endDate, DayLength.FULL, null, HOLIDAY, new AbsenceTypeSourceId(1L)));
        sut.addAbsence(new AbsenceWrite(42L, robin, startDate, startDate, DayLength.FULL, null, SICK, new AbsenceTypeSourceId(2L)));
        sut.updateAbsence(new AbsenceWrite(42L, robin, startDate, endDate, DayLength.FULL, null, SICK, new AbsenceTypeSourceId(2L)));

        assertThat(repository.findBySourceIdAndType_CategoryIn(42L, List.of(HOLIDAY))).hasValueSatisfying(application -> {
            assertThat(application.getUserId()).isEqualTo("batman");
            assertThat(application.getEndDate()).isEqualTo(endDate);
        });
        assertThat(repository.findBySourceIdAndType_CategoryIn(42L, List.of(SICK))).hasValueSatisfying(sickNote -> {
            assertThat(sickNote.getUserId()).isEqualTo("robin");
            assertThat(sickNote.getEndDate()).isEqualTo(endDate);
        });
    }

    @Test
    void ensureDeleteAbsence() {

        final Instant startDate = Instant.now();
        final Instant endDate = Instant.now();

        when(tenantContextHolder.getCurrentTenantId()).thenReturn(Optional.of(new TenantId("default")));

        // an absence can only be stored for a person known to zeiterfassung
        tenantUserService.createNewUser("user-id", "Bruce", "Wayne", new EMailAddress("bruce@example.org"), List.of(ZEITERFASSUNG_USER));

        final AbsenceWriteEntity existingEntity = new AbsenceWriteEntity();
        existingEntity.setSourceId(42L);
        existingEntity.setUserId("user-id");
        existingEntity.setStartDate(startDate);
        existingEntity.setEndDate(endDate);
        existingEntity.setDayLength(DayLength.FULL);
        existingEntity.setType(new AbsenceTypeEntityEmbeddable(HOLIDAY, 1000L));
        repository.save(existingEntity);

        final AbsenceWrite absence = new AbsenceWrite(
            42L,
            new UserId("user-id"),
            startDate,
            endDate,
            DayLength.FULL,
            Duration.ZERO,
            HOLIDAY
        );

        assertThat(repository.findAll()).hasSize(1);


        sut.deleteAbsence(absence);

        assertThat(repository.findAll()).isEmpty();
        verify(tenantContextHolder, times(3)).getCurrentTenantId();
    }

}
