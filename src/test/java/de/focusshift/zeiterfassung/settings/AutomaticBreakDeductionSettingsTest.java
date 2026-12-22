package de.focusshift.zeiterfassung.settings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AutomaticBreakDeductionSettingsTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final LocalDate ENABLED_DATE = LocalDate.of(2026, 11, 23);

    private static AutomaticBreakDeductionSettings settings(boolean active) {
        return new AutomaticBreakDeductionSettings(active, Optional.of(ENABLED_DATE.atStartOfDay(BERLIN).toInstant()), false);
    }

    @Test
    void ensureNotIrrevocableBeforeTheEnabledDate() {
        assertThat(settings(true).isIrrevocable(ENABLED_DATE.minusDays(1), BERLIN)).isFalse();
    }

    @Test
    void ensureIrrevocableFromTheEnabledDate() {
        assertThat(settings(true).isIrrevocable(ENABLED_DATE, BERLIN)).isTrue();
        assertThat(settings(true).isIrrevocable(ENABLED_DATE.plusDays(1), BERLIN)).isTrue();
    }

    @Test
    void ensureNotIrrevocableWhenInactive() {
        assertThat(settings(false).isIrrevocable(ENABLED_DATE.plusDays(1), BERLIN)).isFalse();
        assertThat(AutomaticBreakDeductionSettings.DISABLED.isIrrevocable(ENABLED_DATE, BERLIN)).isFalse();
    }
}
