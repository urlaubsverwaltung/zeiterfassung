package de.focusshift.zeiterfassung.timeentry;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DayOfWeekBannerFragmentTest {

    private final SpringTemplateEngine templateEngine = createTemplateEngine();

    @Test
    void ensureBreakDeductionIsNotPartOfTheStickyBanner() {

        final String html = render("day-of-week-banner", day("00:30", "break-violation.hint.daily"));

        assertThat(html)
            .contains("data-testid=\"break-violation-hint\"")
            .doesNotContain("break-deduction");
    }

    @Test
    void ensureBreakViolationHintIsRenderedInFrontOfTheBannerBoxOnWideScreensAndWithinOnSmallScreens() {

        final String html = render("day-of-week-banner", day(null, "break-violation.hint.daily"));

        final int box = html.indexOf("rounded-full");
        final int inFront = html.indexOf("hidden xl:flex absolute");
        final int within = html.indexOf("flex xl:hidden");

        assertThat(inFront).isPositive().isLessThan(box);
        assertThat(within).isGreaterThan(box);
        assertThat(html.indexOf("data-testid=\"break-violation-hint\"", inFront)).isLessThan(box);
        assertThat(html.indexOf("data-testid=\"break-violation-hint\"", within)).isPositive();
    }

    @Test
    void ensureBreakDeductionIsRenderedBelowTheBanner() {

        final String html = render("day-break-deduction", day("00:30", "break-violation.hint.daily"));

        assertThat(html)
            .contains("id=\"day-break-deduction-47-FRIDAY\"")
            .contains("inkl. −00:30 autom. Pausenabzug")
            .doesNotContain("hidden");
    }

    @Test
    void ensureNoBreakDeductionAndNoHint() {

        final TimeEntryDayDto day = day(null, null);

        assertThat(render("day-of-week-banner", day)).doesNotContain("break-violation-hint");
        assertThat(render("day-break-deduction", day))
            .contains("id=\"day-break-deduction-47-FRIDAY\"")
            .contains("hidden")
            .doesNotContain("data-testid=\"break-deduction\"");
    }

    private static TimeEntryDayDto day(String breakDeduction, String breakViolationMessageKey) {
        return TimeEntryDayDto.builder()
            .date("20. November 2026")
            .dayOfWeek(DayOfWeek.FRIDAY)
            .hoursWorked("05:31")
            .hoursWorkedShould("08:00")
            .hoursDelta("02:29")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(69.0)
            .timeEntries(List.of())
            .absenceEntries(List.of())
            .breakDeduction(breakDeduction)
            .breakViolationMessageKey(breakViolationMessageKey)
            .build();
    }

    private String render(String fragment, TimeEntryDayDto day) {
        final Context context = new Context(Locale.GERMAN, Map.of("calendarWeek", 47, "day", day));
        return templateEngine.process("timeentries/index", Set.of(fragment), context);
    }

    private static SpringTemplateEngine createTemplateEngine() {

        final ClassLoaderTemplateResolver templateResolver = new ClassLoaderTemplateResolver();
        templateResolver.setPrefix("templates/");
        templateResolver.setSuffix(".html");
        templateResolver.setTemplateMode(TemplateMode.HTML);
        templateResolver.setCharacterEncoding("UTF-8");

        final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);

        final SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(templateResolver);
        templateEngine.setTemplateEngineMessageSource(messageSource);
        return templateEngine;
    }
}
