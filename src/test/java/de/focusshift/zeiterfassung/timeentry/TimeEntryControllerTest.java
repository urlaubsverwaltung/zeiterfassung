package de.focusshift.zeiterfassung.timeentry;

import de.focusshift.zeiterfassung.ControllerTest;
import de.focusshift.zeiterfassung.absence.Absence;
import de.focusshift.zeiterfassung.absence.DayLength;
import de.focusshift.zeiterfassung.search.UserSearchViewHelper;
import de.focusshift.zeiterfassung.security.oidc.CurrentOidcUser;
import de.focusshift.zeiterfassung.user.DateFormatter;
import de.focusshift.zeiterfassung.user.MonthFormat;
import de.focusshift.zeiterfassung.user.UserId;
import de.focusshift.zeiterfassung.user.UserIdComposite;
import de.focusshift.zeiterfassung.user.UserDateService;
import de.focusshift.zeiterfassung.user.UserSettingsProvider;
import de.focusshift.zeiterfassung.user.YearFormat;
import de.focusshift.zeiterfassung.usermanagement.User;
import de.focusshift.zeiterfassung.usermanagement.UserLocalId;
import de.focusshift.zeiterfassung.usermanagement.UserManagementService;
import de.focusshift.zeiterfassung.workduration.BreakViolation;
import de.focusshift.zeiterfassung.workduration.BreakViolationType;
import de.focusshift.zeiterfassung.workduration.WorkDuration;
import de.focusshift.zeiterfassung.workingtime.PlannedWorkingHours;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static de.focusshift.zeiterfassung.absence.AbsenceColor.YELLOW;
import static de.focusshift.zeiterfassung.absence.AbsenceTypeCategory.HOLIDAY;
import static de.focusshift.zeiterfassung.security.SecurityRole.ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL;
import static de.focusshift.zeiterfassung.security.SecurityRole.ZEITERFASSUNG_USER;
import static de.focusshift.zeiterfassung.security.SecurityRole.ZEITERFASSUNG_WORKING_TIME_EDIT_ALL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@ExtendWith(MockitoExtension.class)
class TimeEntryControllerTest implements ControllerTest {

    private static final String TIME_ENTRIES_URL_TEMPLATE = "/timeentries";
    private static final String TIME_ENTRIES_EDIT_URL_TEMPLATE = "/timeentries/{timeEntryId}";
    private static final String TIME_ENTRIES_USER_URL_TEMPLATE = "/timeentries/users/{userId}";
    private static final String TIME_ENTRIES_USER_EDIT_URL_TEMPLATE = "/timeentries/users/{userId}/timeentry/{timeEntryId}";

    private TimeEntryController sut;

    @Mock
    private TimeEntryService timeEntryService;
    @Mock
    private TimeEntryDayService timeEntryDayService;
    @Mock
    private TimeEntryLockService timeEntryLockService;
    @Mock
    private UserManagementService userManagementService;
    @Mock
    private UserSettingsProvider userSettingsProvider;
    @Mock
    private DateFormatter dateFormatter;
    @Mock
    private TimeEntryViewHelper timeEntryViewHelper;
    @Mock
    private UserSearchViewHelper userSearchViewHelper;
    @Mock
    private UserDateService userDateService;

    private Clock clock = Clock.systemUTC();

    @BeforeEach
    void setUp() {
        sut = new TimeEntryController(timeEntryService, timeEntryDayService, userManagementService,
            userSettingsProvider, timeEntryLockService, dateFormatter, timeEntryViewHelper, userSearchViewHelper, userDateService);
    }

    @ParameterizedTest
    @ValueSource(strings = {TIME_ENTRIES_URL_TEMPLATE, "/timeentries/users/42"})
    void ensureUserSearchReturnsSuggestionsFrameWithJavaScript(String url) throws Exception {

        final UserId userId = new UserId("uuid");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final CurrentOidcUser oidcUser = currentOidcUser(userIdComposite, List.of(ZEITERFASSUNG_USER, ZEITERFASSUNG_WORKING_TIME_EDIT_ALL));

        when(userSearchViewHelper.getSuggestionFragment(eq("super"), eq(oidcUser), any(Model.class), any(java.util.function.Function.class)))
            .thenReturn(new ModelAndView("user-search-view"));

        perform(get(url)
            .with(oidcLogin().oidcUser(oidcUser))
            .header("Turbo-Frame", "frame-users-suggestions")
            .param("query", "super")
        )
            .andExpect(status().isOk())
            .andExpect(view().name("user-search-view"));
    }

    @Test
    void ensureTimeEntriesDefaultShowsCurrentWeek() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        when(userDateService.today()).thenReturn(LocalDate.of(2025, 2, 28));

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZonedDateTime expectedStart = ZonedDateTime.parse("2025-02-28T14:30:00.00Z");
        final ZonedDateTime expectedEnd = ZonedDateTime.parse("2025-02-28T15:00:00.00Z");
        final TimeEntry timeEntry = new TimeEntry(new TimeEntryId(1L), userIdComposite, "hack the planet", expectedStart, expectedEnd, false);

        final LocalDate timeEntryDate = LocalDate.parse("2025-02-28");
        final LocalDate firstDateOfWeek = LocalDate.parse("2025-02-24");

        final TimeEntryDay timeEntryDay = new TimeEntryDay(false, timeEntryDate, new WorkDuration(Duration.ofMinutes(30)), PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntry), List.of());
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(firstDateOfWeek, PlannedWorkingHours.EIGHT, List.of(timeEntryDay));
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 1337);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2025, 9)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(LocalDate.class), eq(MonthFormat.STRING), eq(YearFormat.FULL))).thenReturn("formatted-date-year-full");
        when(dateFormatter.formatDate(any(LocalDate.class), eq(MonthFormat.STRING), eq(YearFormat.NONE))).thenReturn("formatted-date");

        final TimeEntryDTO expectedTimeEntryDto = TimeEntryDTO.builder()
            .id(1L)
            .date(timeEntryDate)
            .start(LocalTime.of(14, 30))
            .end(LocalTime.of(15, 0))
            .duration("00:30")
            .comment("hack the planet")
            .build();

        final TimeEntryDayDto expectedTimeEntryDayDto = TimeEntryDayDto.builder()
            .isAllowedToEdit(true)
            .date("formatted-date-year-full")
            .dayOfWeek(DayOfWeek.FRIDAY)
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .timeEntries(List.of(expectedTimeEntryDto))
            .absenceEntries(List.of())
            .build();

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(9)
            .from("formatted-date")
            .to("formatted-date-year-full")
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .days(List.of(expectedTimeEntryDayDto))
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(
            2025, 10, 2025, 8, expectedTimeEntryWeekDto, 1337);

        when(timeEntryViewHelper.toTimeEntryDto(timeEntry)).thenReturn(expectedTimeEntryDto);

        perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));
    }

    @Test
    void ensureTimeEntriesContainBreakDeductionAndBreakViolationHint() throws Exception {

        clock = Clock.fixed(Instant.parse("2025-02-28T15:03:00.00Z"), ZoneOffset.UTC);
        sut = new TimeEntryController(timeEntryService, timeEntryDayService, userManagementService, userSettingsProvider, timeEntryLockService, dateFormatter, timeEntryViewHelper, userSearchViewHelper, userDateService, clock);

        mockUserSettings(ZoneOffset.UTC);

        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), new UserLocalId(42L));
        final TimeEntry timeEntry = new TimeEntry(new TimeEntryId(1L), userIdComposite, "",
            ZonedDateTime.parse("2025-02-28T07:00:00.00Z"), ZonedDateTime.parse("2025-02-28T15:00:00.00Z"), false);

        final TimeEntryDay timeEntryDay = new TimeEntryDay(false, LocalDate.parse("2025-02-28"),
            new WorkDuration(Duration.ofHours(7).plusMinutes(30)), PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT,
            List.of(timeEntry), List.of(), Duration.ofMinutes(30),
            List.of(new BreakViolation(BreakViolationType.DAILY), new BreakViolation(BreakViolationType.CONTINUITY)));
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.parse("2025-02-24"), PlannedWorkingHours.EIGHT, List.of(timeEntryDay));
        when(timeEntryDayService.getEntryWeekPage(userIdComposite.localId(), 2025, 9)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 1));

        final MvcResult result = perform(get(TIME_ENTRIES_URL_TEMPLATE).with(oidcSubject(userIdComposite))).andReturn();

        final TimeEntryWeeksPageDto page = (TimeEntryWeeksPageDto) result.getModelAndView().getModel().get("timeEntryWeeksPage");
        assertThat(page.timeEntryWeek().days()).singleElement().satisfies(day -> {
            assertThat(day.hoursWorked()).isEqualTo("07:30");
            assertThat(day.breakDeduction()).isEqualTo("00:30");
            assertThat(day.breakViolationMessageKey()).isEqualTo("break-violation.hint.daily-and-continuity");
        });
    }

    @Test
    void ensureTimeEntriesForYearAndWeekOfYear() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        // monday     2024-12-30
        // tuesday    2024-12-31  work
        // wednesday  2025-01-01
        // thursday   2025-01-02  absent
        // friday     2025-01-03

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        final ZonedDateTime expectedStart = ZonedDateTime.of(2024, 12, 31, 14, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime expectedEnd = ZonedDateTime.of(2024, 12, 31, 15, 0, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntry = new TimeEntry(new TimeEntryId(1L), userIdComposite, "hack the planet", expectedStart, expectedEnd, false);
        final Instant absenceStart = ZonedDateTime.of(2025, 1, 3, 14, 30, 0, 0, zoneIdBerlin).toInstant();
        final Instant absenceEnd = ZonedDateTime.of(2025, 1, 3, 15, 0, 0, 0, zoneIdBerlin).toInstant();
        final Absence absence = new Absence(userId, absenceStart, absenceEnd, DayLength.FULL, locale -> "", YELLOW, HOLIDAY);

        final TimeEntryDay timeEntryDay = new TimeEntryDay(false, LocalDate.of(2024, 12, 31), new WorkDuration(Duration.ofMinutes(30)), PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntry), List.of());
        final TimeEntryDay timeEntryDayWithAbsence = new TimeEntryDay(false, LocalDate.of(2025, 1, 2), WorkDuration.ZERO, PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(), List.of(absence));
        final TimeEntryDay timeEntryDayWithoutTimeEntriesAndWithoutAbsences = new TimeEntryDay(false, LocalDate.of(2025, 1, 3), WorkDuration.ZERO, PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(), List.of());
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2024, 12, 30), PlannedWorkingHours.EIGHT, List.of(timeEntryDay, timeEntryDayWithAbsence, timeEntryDayWithoutTimeEntriesAndWithoutAbsences));
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 1337);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2025, 1)).thenReturn(timeEntryWeekPage);

        // week from to
        when(dateFormatter.formatDate(LocalDate.of(2024, 12, 30), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2024-12-30");
        when(dateFormatter.formatDate(LocalDate.of(2025, 1, 5), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2025-01-05");

        // time entry
        when(dateFormatter.formatDate(LocalDate.of(2024, 12, 31), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2024-12-31");
        when(dateFormatter.formatDate(LocalDate.of(2025, 1, 2), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2025-01-02");

        final TimeEntryDTO expectedTimeEntryDto = TimeEntryDTO.builder()
            .id(1L)
            .date(LocalDate.of(2024, 12, 31))
            .start(LocalTime.of(14, 30))
            .end(LocalTime.of(15, 0))
            .duration("00:30")
            .comment("hack the planet")
            .build();

        final TimeEntryDayDto expectedTimeEntryDayDtoTUESDAY = TimeEntryDayDto.builder()
            .isAllowedToEdit(true)
            .date("formatted-2024-12-31")
            .dayOfWeek(DayOfWeek.TUESDAY)
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .timeEntries(List.of(expectedTimeEntryDto))
            .absenceEntries(List.of())
            .build();

        final AbsenceEntryDto absenceDto = new AbsenceEntryDto(LocalDate.of(2025, 1, 2), "", YELLOW);
        final TimeEntryDayDto expectedTimeEntryDayDtoTHURSDAY = TimeEntryDayDto.builder()
            .isAllowedToEdit(true)
            .date("formatted-2025-01-02")
            .dayOfWeek(DayOfWeek.THURSDAY)
            .hoursWorked("00:00")
            .hoursWorkedShould("08:00")
            .hoursDelta("08:00")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(0.0)
            .timeEntries(List.of())
            .absenceEntries(List.of(absenceDto))
            .build();

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(1)
            .from("formatted-2024-12-30")
            .to("formatted-2025-01-05")
            .hoursWorked("00:30")
            .hoursWorkedShould("24:00")
            .hoursDelta("23:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(3.0)
            .days(List.of(expectedTimeEntryDayDtoTUESDAY, expectedTimeEntryDayDtoTHURSDAY))
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(
            2025, 2, 2024, 52, expectedTimeEntryWeekDto, 1337);

        when(timeEntryViewHelper.toTimeEntryDto(timeEntry)).thenReturn(expectedTimeEntryDto);

        perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .queryParam("year", "2025")
            .queryParam("week", "1")
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attributeDoesNotExist("turboStreamsEnabled"))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));
    }

    @Test
    void ensureTimeEntriesForYearAndWeekOfYearWithTurboFrame() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        final ZonedDateTime expectedStart = ZonedDateTime.of(2024, 12, 31, 14, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime expectedEnd = ZonedDateTime.of(2024, 12, 31, 15, 0, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntry = new TimeEntry(new TimeEntryId(1L), userIdComposite, "hack the planet", expectedStart, expectedEnd, false);

        final TimeEntryDay timeEntryDay = new TimeEntryDay(false, LocalDate.of(2024, 12, 31), new WorkDuration(Duration.ofMinutes(30)), PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntry), List.of());
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2024, 12, 30), PlannedWorkingHours.EIGHT, List.of(timeEntryDay));
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 42);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2025, 1)).thenReturn(timeEntryWeekPage);

        // week from to
        when(dateFormatter.formatDate(LocalDate.of(2024, 12, 30), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2024-12-30");
        when(dateFormatter.formatDate(LocalDate.of(2025, 1, 5), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2025-01-05");

        // time entry
        when(dateFormatter.formatDate(LocalDate.of(2024, 12, 31), MonthFormat.STRING, YearFormat.FULL)).thenReturn("formatted-2024-12-31");

        final TimeEntryDTO expectedTimeEntryDto = TimeEntryDTO.builder()
            .id(1L)
            .date(LocalDate.of(2024, 12, 31))
            .start(LocalTime.of(14, 30))
            .end(LocalTime.of(15, 0))
            .duration("00:30")
            .comment("hack the planet")
            .build();

        final TimeEntryDayDto expectedTimeEntryDayDto = TimeEntryDayDto.builder()
            .isAllowedToEdit(true)
            .date("formatted-2024-12-31")
            .dayOfWeek(DayOfWeek.TUESDAY)
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .timeEntries(List.of(expectedTimeEntryDto))
            .absenceEntries(List.of())
            .build();

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(1)
            .from("formatted-2024-12-30")
            .to("formatted-2025-01-05")
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .days(List.of(expectedTimeEntryDayDto))
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(
            2025, 2, 2024, 52, expectedTimeEntryWeekDto, 42);

        when(timeEntryViewHelper.toTimeEntryDto(timeEntry)).thenReturn(expectedTimeEntryDto);

        perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .queryParam("year", "2025")
            .queryParam("week", "01")
            .header("Turbo-Frame", "frame-time-entry-weeks")
        )
            .andExpect(view().name("timeentries/index::#frame-time-entry-weeks"))
            .andExpect(model().attribute("turboStreamsEnabled", is(true)))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));

        final TimeEntryDTO timeEntryDTO = new TimeEntryDTO();
        verify(timeEntryViewHelper).addTimeEntryToModel(any(Model.class), eq(timeEntryDTO));
    }

    @Test
    void ensureTimeEntriesForYearAndWeekOfYearWhenNextYearWouldBeReachedWithLoadMore() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2022, 12, 27), PlannedWorkingHours.EIGHT, List.of());
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 0);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 52)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(52)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("00:00")
            .hoursWorkedShould("00:00")
            .hoursDelta("00:00")
            .hoursDeltaNegative(false)
            .hoursWorkedRatio(0)
            .days(List.of())
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(2023, 1, 2022, 51, expectedTimeEntryWeekDto, 0);

        perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .queryParam("year", "2022")
            .queryParam("week", "52")
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attributeDoesNotExist("turboStreamsEnabled"))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));
    }

    @Test
    void ensureTimeEntriesDefaultShowsCurrentWeekStartingInPreviousYear() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        // the user's today, while it is still 2025-12-28 in UTC. 2025-12-29 starts week 1 of 2026
        when(userDateService.today()).thenReturn(LocalDate.of(2025, 12, 29));

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), userLocalId);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2025, 12, 29), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2026, 1)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 0));
        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        perform(get(TIME_ENTRIES_URL_TEMPLATE).with(oidcSubject(userIdComposite)))
            .andExpect(view().name("timeentries/index"));

        verify(timeEntryDayService).getEntryWeekPage(userLocalId, 2026, 1);
    }

    @Test
    void ensureTimeEntriesPaginationUsesWeeksStartingOnSunday() throws Exception {

        // weeks starting on sunday: 2025 has 53 weeks, ISO weeks starting on monday only 52
        mockUserSettings(DayOfWeek.SUNDAY);

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), userLocalId);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2025, 12, 21), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2025, 52)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 0));
        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final MvcResult result = perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .queryParam("year", "2025")
            .queryParam("week", "52")
        )
            .andExpect(view().name("timeentries/index"))
            .andReturn();

        final TimeEntryWeeksPageDto page = (TimeEntryWeeksPageDto) result.getModelAndView().getModel().get("timeEntryWeeksPage");
        assertThat(page.futureYear()).isEqualTo(2025);
        assertThat(page.futureWeekOfYear()).isEqualTo(53);
    }

    @Test
    void ensureTimeEntriesForYearAndWeekOfYearWhenPreviousYearWouldBeReachedWithShowPastWith52() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2022, 1, 3), PlannedWorkingHours.EIGHT, List.of());
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 0);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 1)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(1)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("00:00")
            .hoursWorkedShould("00:00")
            .hoursDelta("00:00")
            .hoursDeltaNegative(false)
            .hoursWorkedRatio(0)
            .days(List.of())
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(2022, 2, 2021, 52, expectedTimeEntryWeekDto, 0);

        perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .queryParam("year", "2022")
            .queryParam("week", "1")
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attributeDoesNotExist("turboStreamsEnabled"))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));
    }

    @Test
    void ensureTimeEntriesForYearAndWeekOfYearWhenPreviousYearWouldBeReachedWithShowPastWith53() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2021, 1, 4), PlannedWorkingHours.EIGHT, List.of());
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 0);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2021, 1)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(1)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("00:00")
            .hoursWorkedShould("00:00")
            .hoursDelta("00:00")
            .hoursDeltaNegative(false)
            .hoursWorkedRatio(0)
            .days(List.of())
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(2021, 2, 2020, 53, expectedTimeEntryWeekDto, 0);

        perform(get(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .queryParam("year", "2021")
            .queryParam("week", "1")
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attributeDoesNotExist("turboStreamsEnabled"))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));
    }

    @Test
    void ensureTimeEntriesForOtherUserIsForbidden() {

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserId userId = new UserId("joker");
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        assertThatThrownBy(() -> perform(get("/timeentries/users/1337").with(oidcSubject(userIdComposite))))
            .isInstanceOf(ServletException.class)
            .hasCauseInstanceOf(AccessDeniedException.class)
            .hasRootCauseMessage("You are not allowed to access timeentries of user 1337");
    }

    @Test
    void ensureTimeEntriesForOtherUser() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);
        final LocalDate today = LocalDate.of(2025, 3, 18);
        when(userDateService.today()).thenReturn(today);

        final int year = 2025;
        final int weekOfYear = 12;

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserId userId = new UserId("batman");
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId ownerLocalId = new UserLocalId(2L);
        final UserId ownerId = new UserId("joker");
        final UserIdComposite ownerIdComposite = new UserIdComposite(ownerId, ownerLocalId);

        final User owner = anyUser(ownerIdComposite);
        when(userManagementService.findUserByLocalId(ownerLocalId)).thenReturn(Optional.of(owner));

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.parse("2025-03-17"), PlannedWorkingHours.ZERO, List.of());
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 0);
        when(timeEntryDayService.getEntryWeekPage(ownerLocalId, year, weekOfYear)).thenReturn(timeEntryWeekPage);

        final ViewedUserDto expectedViewedUserDto = new ViewedUserDto(ownerLocalId.value(), owner.givenName(), owner.familyName(), owner.fullName(), owner.initials(), owner.email().value());
        final TimeEntryDTO expectedTimeEntryDto = new TimeEntryDTO(today);

        final TimeEntryWeekDto expectedTimeEntryWeekDto = new TimeEntryWeekDto(weekOfYear, null, null, "00:00", "00:00", "00:00", false, 0.0, List.of());
        final TimeEntryWeeksPageDto expetectedWeeksPageDto = new TimeEntryWeeksPageDto(year, weekOfYear + 1, year, weekOfYear - 1, expectedTimeEntryWeekDto, 0);

        perform(get(TIME_ENTRIES_USER_URL_TEMPLATE, ownerLocalId.value())
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
        )
            .andExpect(status().isOk())
            .andExpect(model().attribute("viewedUser", expectedViewedUserDto))
            .andExpect(model().attribute("timeEntryWeeksPage", expetectedWeeksPageDto))
            .andExpect(view().name("timeentries/index"));

        verify(timeEntryViewHelper).addTimeEntryToModel(any(Model.class), eq(expectedTimeEntryDto));
    }

    @Test
    void ensureTimeEntryCreation() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        mockUserSettings(DayOfWeek.MONDAY);

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .header("Referer", "/timeentries")
            .with(oidcSubject(userIdComposite))
            .param("date", "2022-01-02")
            .param("start", "14:30:00.000+01:00")
            .param("end", "15:00:00.000+01:00")
            .param("comment", "hard work")
        )
            .andExpect(redirectedUrl("/timeentries"));

        final TimeEntryDTO expectedTimeEntryDto = new TimeEntryDTO();
        expectedTimeEntryDto.setDate(LocalDate.parse("2022-01-02"));
        expectedTimeEntryDto.setStart(LocalTime.parse("14:30"));
        expectedTimeEntryDto.setEnd(LocalTime.parse("15:00"));
        expectedTimeEntryDto.setComment("hard work");

        verify(timeEntryViewHelper).createTimeEntry(eq(userLocalId), eq(expectedTimeEntryDto), any(BindingResult.class), any(CurrentOidcUser.class));
    }

    @Test
    void ensureTimeEntryCreationUsesCurrentUserAsOwnerAndIgnoresUserLocalIdFromRequest() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId otherUserLocalId = new UserLocalId(2L);

        mockUserSettings(DayOfWeek.MONDAY);

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .header("Referer", "/timeentries")
            .with(oidcSubject(userIdComposite))
            .param("userLocalId", otherUserLocalId.value().toString())
            .param("date", "2022-01-02")
            .param("start", "14:30:00.000+01:00")
            .param("end", "15:00:00.000+01:00")
            .param("comment", "hard work")
        )
            .andExpect(redirectedUrl("/timeentries"));

        verify(timeEntryViewHelper).createTimeEntry(eq(userLocalId), any(TimeEntryDTO.class), any(BindingResult.class), any(CurrentOidcUser.class));
        verifyNoMoreInteractions(timeEntryViewHelper);
    }

    @Test
    void ensureTimeEntryBreakCreation() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        mockUserSettings(DayOfWeek.MONDAY);

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .header("Referer", "/timeentries")
            .with(oidcSubject(userIdComposite))
            .param("date", "2022-01-02")
            .param("start", "14:30:00.000+01:00")
            .param("end", "15:00:00.000+01:00")
            .param("comment", "hard work")
            .param("break", "true")
        )
            .andExpect(redirectedUrl("/timeentries"));

        final TimeEntryDTO timeEntryDto = new TimeEntryDTO();
        timeEntryDto.setId(1337L);
        timeEntryDto.setDate(LocalDate.parse("2022-01-02"));
        timeEntryDto.setStart(LocalTime.parse("14:30"));
        timeEntryDto.setEnd(LocalTime.parse("15:00"));
        timeEntryDto.setComment("hard work");
        timeEntryDto.setBreak(true);

        verify(timeEntryViewHelper).createTimeEntry(eq(userLocalId), eq(timeEntryDto), any(BindingResult.class), any(CurrentOidcUser.class));
    }

    @Test
    void ensureTimeEntryCreationForDateTouchingNextDay() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        mockUserSettings(DayOfWeek.MONDAY);

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .header("Referer", "/timeentries")
            .with(oidcSubject(userIdComposite))
            .param("date", "2022-01-02")
            .param("start", "22:30:00.000+01:00")
            .param("end", "01:15:00.000+01:00")
            .param("comment", "hard work")
        )
            .andExpect(redirectedUrl("/timeentries"));

        final TimeEntryDTO timeEntryDto = new TimeEntryDTO();
        timeEntryDto.setId(1337L);
        timeEntryDto.setDate(LocalDate.parse("2022-01-02"));
        timeEntryDto.setStart(LocalTime.parse("22:30"));
        timeEntryDto.setEnd(LocalTime.parse("01:15"));
        timeEntryDto.setComment("hard work");

        verify(timeEntryViewHelper).createTimeEntry(eq(userLocalId), eq(timeEntryDto), any(BindingResult.class), any(CurrentOidcUser.class));
    }

    @Test
    void ensureTimeEntryCreationErrorBecauseOfMissingStartEnd() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2022, 9, 19), PlannedWorkingHours.EIGHT, List.of());
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 99);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2021, 52)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(38)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("00:00")
            .hoursWorkedShould("00:00")
            .hoursDelta("00:00")
            .hoursDeltaNegative(false)
            .hoursWorkedRatio(0)
            .days(List.of())
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(
            2022, 1, 2021, 51, expectedTimeEntryWeekDto, 99);

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            .param("duration", "08:00")
            // missing start/end/value
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attribute("timeEntryWeeksPage", expectedPage));
    }

    @Test
    void ensureTimeEntryCreationErrorRendersWeekStartingInPreviousYear() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), userLocalId);

        // 2025-12-31 is in week 1 of 2026, which starts on 2025-12-29
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2025, 12, 29), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2026, 1)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 0));
        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .param("date", "2025-12-31")
            .param("comment", "hard work")
            .param("duration", "08:00")
            // missing start/end/value
        )
            .andExpect(view().name("timeentries/index"));

        verify(timeEntryDayService).getEntryWeekPage(userLocalId, 2026, 1);
    }

    @Test
    void ensureTimeEntryCreationErrorRendersWeekOfCurrentUserAndNotOfUserLocalIdFromRequest() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId otherUserLocalId = new UserLocalId(2L);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2021, 12, 27), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2021, 52)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 0));
        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        perform(post(TIME_ENTRIES_URL_TEMPLATE)
            .with(oidcSubject(userIdComposite))
            .param("userLocalId", otherUserLocalId.value().toString())
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            .param("duration", "08:00")
            // missing start/end/value
        )
            .andExpect(view().name("timeentries/index"));

        verify(timeEntryDayService).getEntryWeekPage(userLocalId, 2021, 52);
        verifyNoMoreInteractions(timeEntryDayService);
    }

    @Test
    void ensureTimeEntryCreationForOtherUserIsForbidden() {

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserId userId = new UserId("joker");
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        assertThatThrownBy(() -> perform(post(TIME_ENTRIES_USER_URL_TEMPLATE, "1337").with(oidcSubject(userIdComposite))))
            .isInstanceOf(ServletException.class)
            .hasCauseInstanceOf(AccessDeniedException.class)
            .hasRootCauseMessage("You are not allowed to access timeentries of user 1337");
    }

    @Test
    void ensureTimeEntryCreationForOtherUser() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId ownerLocalId = new UserLocalId(2L);

        perform(post(TIME_ENTRIES_USER_URL_TEMPLATE, ownerLocalId.value())
            .header("Referer", "/timeentries/users/2")
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("date", "2025-03-17")
            .param("start", "14:30:00.000+02:00")
            .param("end", "15:00:00.000+02:00")
            .param("comment", "hard work")
        )
            .andExpect(redirectedUrl("http://localhost/timeentries/users/2"));

        final TimeEntryDTO expectedTimeEntryDto = new TimeEntryDTO();
        expectedTimeEntryDto.setDate(LocalDate.parse("2025-03-17"));
        expectedTimeEntryDto.setStart(LocalTime.parse("14:30"));
        expectedTimeEntryDto.setEnd(LocalTime.parse("15:00"));
        expectedTimeEntryDto.setComment("hard work");

        verify(timeEntryViewHelper).createTimeEntry(eq(ownerLocalId), eq(expectedTimeEntryDto), any(BindingResult.class), any(CurrentOidcUser.class));
    }

    @Test
    void ensureTimeEntryCreationForUserUsesPathVariableAsOwnerAndIgnoresUserLocalIdFromRequest() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId ownerLocalId = new UserLocalId(2L);
        final UserLocalId otherUserLocalId = new UserLocalId(3L);

        perform(post(TIME_ENTRIES_USER_URL_TEMPLATE, ownerLocalId.value())
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("userLocalId", otherUserLocalId.value().toString())
            .param("date", "2025-03-17")
            .param("start", "14:30:00.000+02:00")
            .param("end", "15:00:00.000+02:00")
            .param("comment", "hard work")
        )
            .andExpect(redirectedUrl("http://localhost/timeentries/users/2"));

        verify(timeEntryViewHelper).createTimeEntry(eq(ownerLocalId), any(TimeEntryDTO.class), any(BindingResult.class), any(CurrentOidcUser.class));
        verifyNoMoreInteractions(timeEntryViewHelper);
    }

    @Test
    void ensureTimeEntryCreationForUserErrorRendersWeekOfPathVariableUserAndNotOfUserLocalIdFromRequest() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId ownerLocalId = new UserLocalId(2L);
        final UserLocalId otherUserLocalId = new UserLocalId(3L);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2021, 12, 27), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(ownerLocalId, 2021, 52)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 0));
        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        perform(post(TIME_ENTRIES_USER_URL_TEMPLATE, ownerLocalId.value())
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("userLocalId", otherUserLocalId.value().toString())
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            .param("duration", "08:00")
            // missing start/end/value
        )
            .andExpect(view().name("timeentries/index"));

        verify(timeEntryViewHelper).createTimeEntry(eq(ownerLocalId), any(TimeEntryDTO.class), any(BindingResult.class), any(CurrentOidcUser.class));
        verify(timeEntryDayService).getEntryWeekPage(ownerLocalId, 2021, 52);
        verifyNoMoreInteractions(timeEntryDayService);
    }

    @Test
    void ensureTimeEntryEdit() throws Exception {

        final UserId userId = new UserId("batman");
        final UserIdComposite userIdComposite = anyUserIdComposite(userId);

        mockUserSettings(DayOfWeek.MONDAY);

        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(anyTimeEntry(new TimeEntryId(1337L), userIdComposite));

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, "1337")
            .header("Referer", "/timeentries/2022/39")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-09-28")
            .param("start", "21:15:00.000+01:00")
            .param("end", "")
            .param("duration", "01:00")
            .param("comment", "")
        )
            .andExpect(redirectedUrl("/timeentries/2022/39"));

        final TimeEntryDTO expectedTimeEntryDto = new TimeEntryDTO();
        expectedTimeEntryDto.setId(1337L);
        expectedTimeEntryDto.setDate(LocalDate.parse("2022-09-28"));
        expectedTimeEntryDto.setStart(LocalTime.parse("21:15"));
        expectedTimeEntryDto.setDuration("01:00");
        expectedTimeEntryDto.setComment("");

        verify(timeEntryViewHelper).updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), eq(expectedTimeEntryDto), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class));
    }

    @Test
    void ensureTimeEntryEditForAjax() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        mockUserSettings(DayOfWeek.MONDAY);

        final ZonedDateTime start = ZonedDateTime.of(2022, 9, 28, 20, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime end = ZonedDateTime.of(2022, 9, 28, 21, 15, 0, 0, zoneIdBerlin);
        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry timeEntryToEdit = new TimeEntry(timeEntryId, userIdComposite, "hard work extended", start, end, false);

        final ZonedDateTime startOtherDay = ZonedDateTime.of(2022, 9, 29, 14, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime endOtherDay = ZonedDateTime.of(2022, 9, 29, 15, 0, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntryOtherDay = new TimeEntry(new TimeEntryId(1L), userIdComposite, "hack the planet", startOtherDay, endOtherDay, false);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(
            LocalDate.of(2022, 9, 26),
            new PlannedWorkingHours(Duration.ofHours(16)),
            List.of(
                new TimeEntryDay(
                    false,
                    LocalDate.of(2022, 9, 28),
                    new WorkDuration(Duration.ofMinutes(45)),
                    PlannedWorkingHours.EIGHT,
                    ShouldWorkingHours.EIGHT,
                    List.of(timeEntryToEdit),
                    List.of()),
                new TimeEntryDay(
                    false,
                    LocalDate.of(2022, 9, 29),
                    new WorkDuration(Duration.ofMinutes(30)),
                    PlannedWorkingHours.EIGHT,
                    ShouldWorkingHours.EIGHT,
                    List.of(timeEntryOtherDay),
                    List.of())
            )
        );

        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 1337);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 39)).thenReturn(timeEntryWeekPage);

        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(timeEntryToEdit);

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, "1337")
            .header("Turbo-Frame", "any-value")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-09-28")
            .param("start", "20:30:00.000+01:00")
            .param("end", "21:15:00.000+01:00")
            .param("comment", "hard work extended")
        )
            .andExpect(status().isOk())
            .andExpect(view().name("timeentries/index::#frame-time-entry"));

        final TimeEntryDTO expectedUpdatedTimeEntryDto = TimeEntryDTO.builder()
            .id(1337L)
            .date(LocalDate.of(2022, 9, 28))
            .start(LocalTime.of(20, 30))
            .end(LocalTime.of(21, 15))
            .comment("hard work extended")
            .build();

        verify(timeEntryViewHelper).updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), eq(expectedUpdatedTimeEntryDto), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class));
    }

    @Test
    void ensureTimeEntryEditOfDateIntoOtherWeekForAjaxRendersBothWeeks() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        mockUserSettings(DayOfWeek.MONDAY);

        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry timeEntryBeforeEdit = new TimeEntry(timeEntryId, userIdComposite, "hard work",
            ZonedDateTime.of(2022, 9, 23, 20, 30, 0, 0, zoneIdBerlin), ZonedDateTime.of(2022, 9, 23, 21, 15, 0, 0, zoneIdBerlin), false);

        final TimeEntry timeEntryAfterEdit = new TimeEntry(timeEntryId, userIdComposite, "hard work",
            ZonedDateTime.of(2022, 9, 28, 20, 30, 0, 0, zoneIdBerlin), ZonedDateTime.of(2022, 9, 28, 21, 15, 0, 0, zoneIdBerlin), false);
        final TimeEntryDay newDay = new TimeEntryDay(false, LocalDate.of(2022, 9, 28), new WorkDuration(Duration.ofMinutes(45)),
            PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntryAfterEdit), List.of());
        final TimeEntryWeek newWeek = new TimeEntryWeek(LocalDate.of(2022, 9, 26), PlannedWorkingHours.EIGHT, List.of(newDay));
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 39)).thenReturn(new TimeEntryWeekPage(newWeek, 1));

        final TimeEntryWeek previousWeek = new TimeEntryWeek(LocalDate.of(2022, 9, 19), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 38)).thenReturn(new TimeEntryWeekPage(previousWeek, 0));

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");
        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(timeEntryBeforeEdit);

        final MvcResult result = perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, "1337")
            .header("Turbo-Frame", "any-value")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-09-28")
            .param("start", "20:30:00.000+01:00")
            .param("end", "21:15:00.000+01:00")
            .param("comment", "hard work")
        )
            .andExpect(status().isOk())
            .andExpect(view().name("timeentries/index::#frame-time-entry"))
            .andExpect(model().attributeDoesNotExist("turboEditedTimeEntry"))
            .andReturn();

        final List<TimeEntryWeekDto> editedWeeks = (List<TimeEntryWeekDto>) result.getModelAndView().getModel().get("turboEditedWeeks");
        assertThat(editedWeeks).extracting(TimeEntryWeekDto::calendarWeek).containsExactly(39, 38);
    }

    @Test
    void ensureTimeEntryEditOfDateForAjaxLoadsWeeksStartingInPreviousYear() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        mockUserSettings(DayOfWeek.MONDAY);

        // 2025-12-31 is in week 1 of 2026, which starts on 2025-12-29
        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry timeEntryBeforeEdit = new TimeEntry(timeEntryId, userIdComposite, "hard work",
            ZonedDateTime.of(2025, 12, 31, 20, 30, 0, 0, zoneIdBerlin), ZonedDateTime.of(2025, 12, 31, 21, 15, 0, 0, zoneIdBerlin), false);

        // 2024-12-31 is in week 1 of 2025, which starts on 2024-12-30
        final TimeEntry timeEntryAfterEdit = new TimeEntry(timeEntryId, userIdComposite, "hard work",
            ZonedDateTime.of(2024, 12, 31, 20, 30, 0, 0, zoneIdBerlin), ZonedDateTime.of(2024, 12, 31, 21, 15, 0, 0, zoneIdBerlin), false);
        final TimeEntryDay newDay = new TimeEntryDay(false, LocalDate.of(2024, 12, 31), new WorkDuration(Duration.ofMinutes(45)),
            PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntryAfterEdit), List.of());
        final TimeEntryWeek newWeek = new TimeEntryWeek(LocalDate.of(2024, 12, 30), PlannedWorkingHours.EIGHT, List.of(newDay));
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2025, 1)).thenReturn(new TimeEntryWeekPage(newWeek, 1));

        final TimeEntryWeek previousWeek = new TimeEntryWeek(LocalDate.of(2025, 12, 29), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2026, 1)).thenReturn(new TimeEntryWeekPage(previousWeek, 0));

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");
        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(timeEntryBeforeEdit);

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, "1337")
            .header("Turbo-Frame", "any-value")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2024-12-31")
            .param("start", "20:30:00.000+01:00")
            .param("end", "21:15:00.000+01:00")
            .param("comment", "hard work")
        )
            .andExpect(status().isOk())
            .andExpect(model().attribute("turboEditedWeeks", hasSize(2)));

        verify(timeEntryDayService).getEntryWeekPage(userLocalId, 2025, 1);
        verify(timeEntryDayService).getEntryWeekPage(userLocalId, 2026, 1);
    }

    @Test
    void ensureTimeEntryEditWithValidationError() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        mockUserSettings(DayOfWeek.MONDAY);

        final ZonedDateTime expectedStart = ZonedDateTime.of(2022, 9, 22, 14, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime expectedEnd = ZonedDateTime.of(2022, 9, 22, 15, 0, 0, 0, zoneIdBerlin);
        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry timeEntry = new TimeEntry(timeEntryId, userIdComposite, "hack the planet", expectedStart, expectedEnd, false);

        final TimeEntryDay timeEntryDay = new TimeEntryDay(false, LocalDate.of(2022, 9, 19), new WorkDuration(Duration.ofMinutes(30)), PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntry), List.of());
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2022, 9, 19), PlannedWorkingHours.EIGHT, List.of(timeEntryDay));
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 1337);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2021, 52)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryDTO expectedTimeEntryDto = TimeEntryDTO.builder()
            .id(1L)
            .date(LocalDate.of(2022, 9, 22))
            .start(LocalTime.of(14, 30))
            .end(LocalTime.of(15, 0))
            .duration("00:30")
            .comment("hack the planet")
            .build();

        final TimeEntryDayDto timeEntryDayDto = TimeEntryDayDto.builder()
            .isAllowedToEdit(true)
            .date("formatted-date")
            .dayOfWeek(DayOfWeek.MONDAY)
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .timeEntries(List.of(expectedTimeEntryDto))
            .absenceEntries(List.of())
            .build();

        final TimeEntryWeekDto expectedTimeEntryWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(38)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("00:30")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:30")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(7.0)
            .days(List.of(timeEntryDayDto))
            .build();

        final TimeEntryWeeksPageDto expectedPage = new TimeEntryWeeksPageDto(2022, 1, 2021, 51, expectedTimeEntryWeekDto, 1337);

        when(timeEntryViewHelper.toTimeEntryDto(timeEntry)).thenReturn(expectedTimeEntryDto);
        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(timeEntry);

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, "1337")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            // missing start/end/value
        )
            .andExpect(view().name("timeentries/index"))
            .andExpect(model().attribute("timeEntryWeeksPage", is(expectedPage)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/timeentries/1337", "/timeentries/users/2/timeentry/1337"})
    void ensureTimeEntryEditWithValidationErrorRendersWeekOfTimeEntryOwnerAndNotOfUserLocalIdFromRequest(String url) throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserLocalId ownerLocalId = new UserLocalId(2L);
        final UserLocalId otherUserLocalId = new UserLocalId(3L);

        // only loaded for the users url to verify that the timeEntry belongs to the user of the path
        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry persistedTimeEntry = anyTimeEntry(timeEntryId, new UserIdComposite(new UserId("joker"), ownerLocalId));
        lenient().when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(persistedTimeEntry));

        // viewHelper verifies access and returns the persisted timeEntry, which knows its owner
        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(persistedTimeEntry);

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2021, 12, 27), PlannedWorkingHours.EIGHT, List.of());
        when(timeEntryDayService.getEntryWeekPage(ownerLocalId, 2021, 52)).thenReturn(new TimeEntryWeekPage(timeEntryWeek, 0));
        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        perform(post(url)
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("id", "1337")
            .param("userLocalId", otherUserLocalId.value().toString())
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            // missing start/end/value
        )
            .andExpect(view().name("timeentries/index"));

        verify(timeEntryDayService).getEntryWeekPage(ownerLocalId, 2021, 52);
        verifyNoMoreInteractions(timeEntryDayService);
    }

    @Test
    void ensureTimeEntryEditWithValidationErrorWithAjax() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        mockUserSettings(DayOfWeek.MONDAY);

        final TimeEntryDTO expectedTimeEntryDto = new TimeEntryDTO();
        expectedTimeEntryDto.setDate(LocalDate.parse("2022-09-28"));
        expectedTimeEntryDto.setComment("hard work extended");

        doAnswer(args -> {
            final BindingResult bindingResult = args.getArgument(2);
            bindingResult.reject("something.is.wrong");
            return anyTimeEntry(new TimeEntryId(1337L), userIdComposite);
        }).when(timeEntryViewHelper).updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), eq(expectedTimeEntryDto), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class));

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, "1337")
            .header("Turbo-Frame", "any-value")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-09-28")
            .param("start", "")
            .param("end", "")
            .param("comment", "hard work extended")
        )
            .andExpect(model().attributeDoesNotExist("timeEntryWeeks"))
            .andExpect(view().name("timeentries/index::#frame-time-entry"));
    }

    @Test
    void ensureTimeEntryEditForOtherUserIsForbidden() {

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserId userId = new UserId("joker");
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        assertThatThrownBy(() -> perform(post("/timeentries/users/2/timeentry/42").with(oidcSubject(userIdComposite))))
            .isInstanceOf(ServletException.class)
            .hasCauseInstanceOf(AccessDeniedException.class)
            .hasRootCauseMessage("You are not allowed to access timeentries of user 2");
    }

    @Test
    void ensureTimeEntryEditForOtherUser() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final TimeEntryId timeEntryId = new TimeEntryId(42L);
        final UserIdComposite ownerIdComposite = new UserIdComposite(new UserId("joker"), new UserLocalId(2L));
        final TimeEntry persistedTimeEntry = anyTimeEntry(timeEntryId, ownerIdComposite);
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(persistedTimeEntry));
        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenReturn(persistedTimeEntry);

        perform(post(TIME_ENTRIES_USER_EDIT_URL_TEMPLATE, "2", "42")
            .header("Referer", "/timeentries/users/2")
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("id", "42")
            .param("date", "2025-03-17")
            .param("start", "20:30:00.000+02:00")
            .param("end", "21:15:00.000+02:00")
            .param("comment", "hard work extended")
        )
            .andExpect(redirectedUrl("/timeentries/users/2"));

        final TimeEntryDTO timeEntryDto = new TimeEntryDTO();
        timeEntryDto.setId(42L);
        timeEntryDto.setDate(LocalDate.parse("2025-03-17"));
        timeEntryDto.setStart(LocalTime.parse("20:30"));
        timeEntryDto.setEnd(LocalTime.parse("21:15"));
        timeEntryDto.setComment("hard work extended");

        verify(timeEntryViewHelper).updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), eq(timeEntryDto), any(BeanPropertyBindingResult.class), any(Model.class), any(RedirectAttributes.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/timeentries/1337", "/timeentries/users/1/timeentry/1337"})
    void ensureTimeEntryEditWithTimeEntryIdNotMatchingPathIsBadRequest(String url) throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        perform(post(url)
            .with(oidcSubject(userIdComposite))
            .param("id", "42")
            .param("date", "2025-03-17")
            .param("start", "20:30:00.000+02:00")
            .param("end", "21:15:00.000+02:00")
            .param("comment", "hard work extended")
        )
            .andExpect(status().isBadRequest())
            .andExpect(result -> assertThat(result.getResolvedException())
                .isInstanceOf(InvalidTimeEntryException.class)
                .hasMessage("Invalid timeEntry. Expected id 1337 but was 42."));

        verifyNoInteractions(timeEntryViewHelper);
    }

    @Test
    void ensureTimeEntryEditForOtherUserWithTimeEntryOfAnotherUserIsNotFound() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        // timeEntry belongs to user 3, not to user 2 of the path
        final TimeEntryId timeEntryId = new TimeEntryId(42L);
        final UserIdComposite timeEntryOwnerIdComposite = new UserIdComposite(new UserId("joker"), new UserLocalId(3L));
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(anyTimeEntry(timeEntryId, timeEntryOwnerIdComposite)));

        perform(post(TIME_ENTRIES_USER_EDIT_URL_TEMPLATE, "2", "42")
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("id", "42")
            .param("date", "2025-03-17")
            .param("start", "20:30:00.000+02:00")
            .param("end", "21:15:00.000+02:00")
            .param("comment", "hard work extended")
        )
            .andExpect(status().isNotFound());

        verifyNoInteractions(timeEntryViewHelper);
    }

    @Test
    void ensureTimeEntryEditOfOwnTimeEntryIdOfOtherUserIsNotFound() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        // timeEntry belongs to user 2, but the path claims it belongs to the current user
        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final UserIdComposite timeEntryOwnerIdComposite = new UserIdComposite(new UserId("joker"), new UserLocalId(2L));
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(anyTimeEntry(timeEntryId, timeEntryOwnerIdComposite)));

        perform(post(TIME_ENTRIES_USER_EDIT_URL_TEMPLATE, "1", "1337")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            // missing start/end/value
        )
            .andExpect(status().isNotFound());

        verifyNoInteractions(timeEntryViewHelper);
        verifyNoInteractions(timeEntryDayService);
    }

    @Test
    void ensureTimeEntryEditOfTimeEntryOfOtherUserWithValidationErrorIsForbidden() {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        // viewHelper verifies access against the owner of the persisted timeEntry, even when the form has errors
        when(timeEntryViewHelper.updateTimeEntryAndGetPrevious(any(CurrentOidcUser.class), any(TimeEntryDTO.class), any(BindingResult.class), any(Model.class), any(RedirectAttributes.class)))
            .thenThrow(new AccessDeniedException("Not allowed to edit timeEntry 1337."));

        assertThatThrownBy(() -> perform(post("/timeentries/1337")
            .with(oidcSubject(userIdComposite))
            .param("id", "1337")
            .param("date", "2022-01-02")
            .param("comment", "hard work")
            // missing start/end/value
        ))
            .isInstanceOf(ServletException.class)
            .hasCauseInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(timeEntryDayService);
    }

    @Test
    void ensureDelete() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");

        final TimeEntryId timeEntryToDeleteId = new TimeEntryId(1337L);
        final ZonedDateTime start = ZonedDateTime.of(2022, 9, 28, 20, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime end = ZonedDateTime.of(2022, 9, 28, 21, 15, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntry = new TimeEntry(timeEntryToDeleteId, userIdComposite, "hard work extended", start, end, false);

        when(timeEntryService.findTimeEntry(timeEntryToDeleteId)).thenReturn(Optional.of(timeEntry));

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, timeEntryToDeleteId.value())
            .with(oidcSubject(userIdComposite))
            .param("delete", "")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/timeentries?year=2022&week=39"));

        verify(timeEntryService).deleteTimeEntry(timeEntryToDeleteId);
    }

    @Test
    void ensureDeleteRedirectsToWeekStartingInPreviousYear() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), new UserLocalId(42L));

        // 2025-12-31 is in week 1 of 2026, which starts on 2025-12-29
        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");
        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry timeEntry = new TimeEntry(timeEntryId, userIdComposite, "hard work",
            ZonedDateTime.of(2025, 12, 31, 20, 30, 0, 0, zoneIdBerlin), ZonedDateTime.of(2025, 12, 31, 21, 15, 0, 0, zoneIdBerlin), false);
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(timeEntry));

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, timeEntryId.value())
            .with(oidcSubject(userIdComposite))
            .param("delete", "")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/timeentries?year=2026&week=1"));
    }

    @Test
    void ensureDeleteWithAjax() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");

        final TimeEntryId timeEntryToDeleteId = new TimeEntryId(1L);
        final ZonedDateTime start = ZonedDateTime.of(2022, 9, 28, 20, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime end = ZonedDateTime.of(2022, 9, 28, 21, 15, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntryToDelete = new TimeEntry(timeEntryToDeleteId, userIdComposite, "hard work", start, end, false);

        final ZonedDateTime start2 = ZonedDateTime.of(2022, 9, 28, 16, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime end2 = ZonedDateTime.of(2022, 9, 28, 17, 30, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntry2 = new TimeEntry(new TimeEntryId(2L), userIdComposite, "hack the planet", start2, end2, false);

        when(timeEntryService.findTimeEntry(timeEntryToDeleteId)).thenReturn(Optional.of(timeEntryToDelete));

        final TimeEntryDay timeEntryDay = new TimeEntryDay(false, LocalDate.of(2022, 9, 28), new WorkDuration(Duration.ofHours(1)), PlannedWorkingHours.EIGHT, ShouldWorkingHours.EIGHT, List.of(timeEntry2), List.of());
        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2022, 9, 26), PlannedWorkingHours.EIGHT, List.of(timeEntryDay));
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 0);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 39)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryDTO expectedDeletedTimeEntryDeletedDto = TimeEntryDTO.builder()
            .id(1L)
            .date(LocalDate.of(2022, 9, 28))
            .start(LocalTime.of(20, 30))
            .end(LocalTime.of(21, 15))
            .duration("00:45")
            .comment("hard work")
            .build();

        final TimeEntryDTO expectedTimeEntry2Dto = TimeEntryDTO.builder()
            .id(2L)
            .date(LocalDate.of(2022, 9, 28))
            .start(LocalTime.of(16, 30))
            .end(LocalTime.of(17, 30))
            .duration("01:00")
            .comment("hack the planet")
            .build();

        final TimeEntryDayDto expectedDayDto = TimeEntryDayDto.builder()
            .isAllowedToEdit(true)
            .date("formatted-date")
            .dayOfWeek(DayOfWeek.WEDNESDAY)
            .hoursWorked("01:00")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:00")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(13.0)
            .timeEntries(List.of(expectedTimeEntry2Dto))
            .absenceEntries(List.of())
            .build();

        final TimeEntryWeekDto expectedWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(39)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("01:00")
            .hoursWorkedShould("08:00")
            .hoursDelta("07:00")
            .hoursDeltaNegative(true)
            .hoursWorkedRatio(13.0)
            .days(List.of(expectedDayDto))
            .build();

        when(timeEntryViewHelper.toTimeEntryDto(timeEntryToDelete)).thenReturn(expectedDeletedTimeEntryDeletedDto);
        when(timeEntryViewHelper.toTimeEntryDto(timeEntry2)).thenReturn(expectedTimeEntry2Dto);

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, timeEntryToDeleteId.value())
            .with(oidcSubject(userIdComposite))
            .param("delete", "")
            .header("Turbo-Frame", "awesome-turbo-frame")
        )
            .andExpect(status().isOk())
            .andExpect(model().attribute("turboEditedWeek", expectedWeekDto))
            .andExpect(model().attribute("turboEditedDay", expectedDayDto))
            .andExpect(model().attribute("turboDeletedTimeEntry", expectedDeletedTimeEntryDeletedDto));

        verify(timeEntryService).deleteTimeEntry(timeEntryToDeleteId);
    }

    @Test
    void ensureDeleteWithAjaxLastTimeEntryOfDay() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final ZoneId zoneIdBerlin = ZoneId.of("Europe/Berlin");

        final TimeEntryId timeEntryToDeleteId = new TimeEntryId(1L);
        final ZonedDateTime start = ZonedDateTime.of(2022, 9, 28, 20, 30, 0, 0, zoneIdBerlin);
        final ZonedDateTime end = ZonedDateTime.of(2022, 9, 28, 21, 15, 0, 0, zoneIdBerlin);
        final TimeEntry timeEntryToDelete = new TimeEntry(timeEntryToDeleteId, userIdComposite, "hard work", start, end, false);

        when(timeEntryService.findTimeEntry(timeEntryToDeleteId)).thenReturn(Optional.of(timeEntryToDelete));

        final TimeEntryWeek timeEntryWeek = new TimeEntryWeek(LocalDate.of(2022, 9, 26), PlannedWorkingHours.EIGHT, List.of());
        final TimeEntryWeekPage timeEntryWeekPage = new TimeEntryWeekPage(timeEntryWeek, 0);
        when(timeEntryDayService.getEntryWeekPage(userLocalId, 2022, 39)).thenReturn(timeEntryWeekPage);

        when(dateFormatter.formatDate(any(), any(), any())).thenReturn("formatted-date");

        final TimeEntryDTO expectedDeletedTimeEntryDto = TimeEntryDTO.builder()
            .id(1L)
            .date(LocalDate.of(2022, 9, 28))
            .start(LocalTime.of(20, 30))
            .end(LocalTime.of(21, 15))
            .duration("00:45")
            .comment("hard work")
            .build();

        final TimeEntryWeekDto expectedWeekDto = TimeEntryWeekDto.builder()
            .calendarWeek(39)
            .from("formatted-date")
            .to("formatted-date")
            .hoursWorked("00:00")
            .hoursWorkedShould("00:00")
            .hoursDelta("00:00")
            .hoursDeltaNegative(false)
            .hoursWorkedRatio(0)
            .days(List.of())
            .build();

        when(timeEntryViewHelper.toTimeEntryDto(timeEntryToDelete)).thenReturn(expectedDeletedTimeEntryDto);

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, timeEntryToDeleteId.value())
            .with(oidcSubject(userIdComposite))
            .param("delete", "")
            .header("Turbo-Frame", "awesome-turbo-frame")
        )
            .andExpect(status().isOk())
            .andExpect(model().attribute("turboEditedWeek", expectedWeekDto))
            .andExpect(model().attribute("turboEditedDay", nullValue()))
            .andExpect(model().attribute("turboDeletedTimeEntry", expectedDeletedTimeEntryDto));

        verify(timeEntryService).deleteTimeEntry(timeEntryToDeleteId);
    }

    @Test
    void ensureDeleteForOtherUserIsForbidden() {

        final UserId ownerUserId = new UserId("batman");
        final UserLocalId ownerUserLocalId = new UserLocalId(1337L);
        final UserIdComposite ownerUserIdComposite = new UserIdComposite(ownerUserId, ownerUserLocalId);

        final TimeEntryId timeEntryId = new TimeEntryId(1L);
        final TimeEntry timeEntry = anyTimeEntry(timeEntryId, ownerUserIdComposite);
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(timeEntry));

        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserId userId = new UserId("joker");
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        assertThatThrownBy(() ->
            perform(post(TIME_ENTRIES_USER_EDIT_URL_TEMPLATE, ownerUserLocalId.value(), timeEntryId.value())
                .with(oidcSubject(userIdComposite)).param("delete", ""))
        )
            .isInstanceOf(ServletException.class)
            .hasCauseInstanceOf(AccessDeniedException.class)
            .hasRootCauseMessage("You are not allowed to access timeentries of user 1337");
    }

    @ParameterizedTest
    @ValueSource(strings = {TIME_ENTRIES_EDIT_URL_TEMPLATE, "/timeentries/users/42/timeentry/{timeEntryId}"})
    void ensureDeleteOfLockedTimeEntryIsForbidden(String urlTemplate) {

        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), new UserLocalId(42L));

        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final TimeEntry timeEntry = anyTimeEntry(timeEntryId, userIdComposite);
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(timeEntry));
        when(timeEntryLockService.isLocked(timeEntry.start())).thenReturn(true);

        assertThatThrownBy(() ->
            perform(post(urlTemplate, timeEntryId.value())
                .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_USER)))
                .param("delete", ""))
        )
            .isInstanceOf(ServletException.class)
            .hasCauseInstanceOf(AccessDeniedException.class)
            .hasRootCauseMessage("You are not allowed to delete the locked timeEntry 1337.");

        verify(timeEntryService, never()).deleteTimeEntry(any(TimeEntryId.class));
    }

    @Test
    void ensureDeleteOfLockedTimeEntryIsAllowedForPrivilegedUser() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserIdComposite userIdComposite = new UserIdComposite(new UserId("batman"), new UserLocalId(42L));

        final TimeEntryId timeEntryId = new TimeEntryId(1337L);
        final ZonedDateTime start = ZonedDateTime.parse("2022-09-28T20:30:00Z");
        final ZonedDateTime end = ZonedDateTime.parse("2022-09-28T21:15:00Z");
        final TimeEntry timeEntry = new TimeEntry(timeEntryId, userIdComposite, "", start, end, false);
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(timeEntry));
        when(timeEntryLockService.isLocked(start)).thenReturn(true);
        when(timeEntryLockService.isUserAllowedToBypassLock(List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL))).thenReturn(true);

        perform(post(TIME_ENTRIES_EDIT_URL_TEMPLATE, timeEntryId.value())
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("delete", "")
        )
            .andExpect(status().is3xxRedirection());

        verify(timeEntryService).deleteTimeEntry(timeEntryId);
    }

    @Test
    void ensureDeleteForOtherUser() throws Exception {

        mockUserSettings(DayOfWeek.MONDAY);

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(42L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        final UserId ownerId = new UserId("joker");
        final UserLocalId ownerLocalId = new UserLocalId(2L);
        final UserIdComposite ownerIdComposite = new UserIdComposite(ownerId, ownerLocalId);

        final TimeEntryId timeEntryId = new TimeEntryId(42L);
        final ZonedDateTime start = ZonedDateTime.parse("2025-03-17T09:00:00Z");
        final ZonedDateTime end = ZonedDateTime.parse("2025-03-17T17:00:00Z");
        final TimeEntry timeEntry = new TimeEntry(timeEntryId, ownerIdComposite, "", start, end, false);

        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(timeEntry));

        perform(post(TIME_ENTRIES_USER_EDIT_URL_TEMPLATE, ownerLocalId.value(), "42")
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("delete", "")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("http://localhost/timeentries/users/2?year=2025&week=12"));

        verify(timeEntryService).deleteTimeEntry(timeEntryId);
    }

    @Test
    void ensureDeleteForOtherUserWithTimeEntryOfAnotherUserIsNotFound() throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        // timeEntry belongs to user 3, not to user 2 of the path
        final TimeEntryId timeEntryId = new TimeEntryId(42L);
        final UserIdComposite timeEntryOwnerIdComposite = new UserIdComposite(new UserId("joker"), new UserLocalId(3L));
        when(timeEntryService.findTimeEntry(timeEntryId)).thenReturn(Optional.of(anyTimeEntry(timeEntryId, timeEntryOwnerIdComposite)));

        perform(post(TIME_ENTRIES_USER_EDIT_URL_TEMPLATE, "2", "42")
            .with(oidcSubject(userIdComposite, List.of(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)))
            .param("delete", "")
        )
            .andExpect(status().isNotFound());

        verify(timeEntryService, never()).deleteTimeEntry(any(TimeEntryId.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/timeentries/users/1/timeentry/42", "/timeentries/42?delete", "/timeentries/users/1/timeentry/42?delete"})
    void ensureUnknownTimeEntryIsNotFound(String url) throws Exception {

        final UserId userId = new UserId("batman");
        final UserLocalId userLocalId = new UserLocalId(1L);
        final UserIdComposite userIdComposite = new UserIdComposite(userId, userLocalId);

        when(timeEntryService.findTimeEntry(new TimeEntryId(42L))).thenReturn(Optional.empty());

        perform(post(url)
            .with(oidcSubject(userIdComposite))
            .param("id", "42")
            .param("date", "2025-03-17")
        )
            .andExpect(status().isNotFound());

        verifyNoInteractions(timeEntryViewHelper);
        verify(timeEntryService, never()).deleteTimeEntry(any(TimeEntryId.class));
    }

    private TimeEntry anyTimeEntry(TimeEntryId id, UserIdComposite userIdComposite) {

        final ZonedDateTime start = ZonedDateTime.now(clock).minusHours(1);
        final ZonedDateTime end = ZonedDateTime.now(clock);

        return new TimeEntry(id, userIdComposite, "", start, end, false);
    }

    private void mockUserSettings(ZoneId zoneId) {
        when(userSettingsProvider.zoneId()).thenReturn(zoneId);
    }

    private void mockUserSettings(DayOfWeek dayOfWeek) {
        when(userSettingsProvider.firstDayOfWeek()).thenReturn(dayOfWeek);
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return standaloneSetup(sut)
            .addFilters(new SecurityContextHolderFilter(new HttpSessionSecurityContextRepository()))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build()
            .perform(builder);
    }
}
