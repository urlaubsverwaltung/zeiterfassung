package de.focusshift.zeiterfassung.settings;

import de.focusshift.zeiterfassung.ControllerTest;
import de.focusshift.zeiterfassung.publicholiday.FederalState;
import de.focusshift.zeiterfassung.search.UserSearchViewHelper;
import de.focusshift.zeiterfassung.user.UserSettingsProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.validation.BindingResult;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;

import static java.time.ZoneOffset.UTC;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@ExtendWith(MockitoExtension.class)
class SettingsControllerTest implements ControllerTest {

    private SettingsController sut;

    @Mock
    private SettingsService settingsService;
    @Mock
    private SettingsDtoValidator settingsDtoValidator;
    @Mock
    private UserSettingsProvider userSettingsProvider;
    @Mock
    private UserSearchViewHelper userSearchViewHelper;

    private static final Clock fixedClock = Clock.fixed(Instant.parse("2025-05-30T22:00:00.000Z"), UTC);

    @BeforeEach
    void setUp() {
        sut = new SettingsController(settingsService, settingsDtoValidator, userSettingsProvider, userSearchViewHelper, fixedClock);
    }

    @Test
    void ensureGetSettings() throws Exception {

        final FederalStateSettings federalStateSettings = new FederalStateSettings(FederalState.NONE, false);
        final LockTimeEntriesSettings lockTimeEntriesSettings = new LockTimeEntriesSettings(true, 42);

        final Instant subtractBreakFeatureTimestamp = Instant.now();
        final ZoneId berlin = ZoneId.of("Europe/Berlin");
        final LocalDate subtractBreakFeatureDate = subtractBreakFeatureTimestamp.atZone(berlin).toLocalDate();
        final SubtractBreakFromTimeEntrySettings subtractBreakFromTimeEntrySettings =
            new SubtractBreakFromTimeEntrySettings(true, Optional.of(subtractBreakFeatureTimestamp));

        when(settingsService.getFederalStateSettings()).thenReturn(federalStateSettings);
        when(settingsService.getLockTimeEntriesSettings()).thenReturn(lockTimeEntriesSettings);
        when(settingsService.getSubtractBreakFromTimeEntrySettings()).thenReturn(Optional.of(subtractBreakFromTimeEntrySettings));

        when(userSettingsProvider.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));

        final SettingsDto expectedSettingsDto = new SettingsDto(
            FederalState.NONE,
            false,
            true,
            "42",
            true,
            subtractBreakFeatureDate,
            false,
            null,
            false
        );

        perform(get("/settings"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("settings", expectedSettingsDto));
    }

    @Test
    void ensureGetSettingsContainsAutomaticBreakDeductionSettings() throws Exception {

        final FederalStateSettings federalStateSettings = new FederalStateSettings(FederalState.NONE, false);
        final LockTimeEntriesSettings lockTimeEntriesSettings = new LockTimeEntriesSettings(false, -1);

        final Instant automaticBreakFeatureTimestamp = Instant.now();
        final ZoneId berlin = ZoneId.of("Europe/Berlin");
        final LocalDate automaticBreakFeatureDate = automaticBreakFeatureTimestamp.atZone(berlin).toLocalDate();
        final AutomaticBreakDeductionSettings automaticBreakDeductionSettings =
            new AutomaticBreakDeductionSettings(true, Optional.of(automaticBreakFeatureTimestamp), true);

        when(settingsService.getFederalStateSettings()).thenReturn(federalStateSettings);
        when(settingsService.getLockTimeEntriesSettings()).thenReturn(lockTimeEntriesSettings);
        when(settingsService.getSubtractBreakFromTimeEntrySettings()).thenReturn(Optional.empty());
        when(settingsService.getAutomaticBreakDeductionSettings()).thenReturn(Optional.of(automaticBreakDeductionSettings));
        when(userSettingsProvider.zoneId()).thenReturn(berlin);

        final SettingsDto expectedSettingsDto = new SettingsDto(
            FederalState.NONE,
            false,
            false,
            null,
            null,
            null,
            true,
            automaticBreakFeatureDate,
            true
        );

        perform(get("/settings"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("settings", expectedSettingsDto));
    }

    @Test
    void ensureGetSettingsWithCorrectExampleLockTimeEntriesTextDate() throws Exception {

        final Locale locale = Locale.GERMAN;

        final FederalStateSettings federalStateSettings = new FederalStateSettings(FederalState.NONE, false);
        final LockTimeEntriesSettings lockTimeEntriesSettings = new LockTimeEntriesSettings(true, 3);

        when(settingsService.getFederalStateSettings()).thenReturn(federalStateSettings);
        when(settingsService.getLockTimeEntriesSettings()).thenReturn(lockTimeEntriesSettings);
        when(settingsService.getSubtractBreakFromTimeEntrySettings()).thenReturn(Optional.empty());

        when(userSettingsProvider.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));

        perform(get("/settings").locale(locale))
            .andExpect(model().attribute("timeslotLockedExampleDate", "Dienstag, 27.05.2025"));
    }

    @Test
    void ensureGetSettingsWithDisabledLockTimeEntriesSettings() throws Exception {

        final FederalStateSettings federalStateSettings = new FederalStateSettings(FederalState.NONE, false);
        final LockTimeEntriesSettings lockTimeEntriesSettings = new LockTimeEntriesSettings(false, -1);

        when(settingsService.getFederalStateSettings()).thenReturn(federalStateSettings);
        when(settingsService.getLockTimeEntriesSettings()).thenReturn(lockTimeEntriesSettings);
        when(settingsService.getSubtractBreakFromTimeEntrySettings()).thenReturn(Optional.empty());
        when(userSettingsProvider.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));

        final SettingsDto expectedSettingsDto = new SettingsDto(
            FederalState.NONE,
            false,
            false,
            null,
            null,
            null,
            false,
            null,
            false
        );

        perform(get("/settings"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("settings", expectedSettingsDto));
    }

    @Test
    void ensureUpdateSettingsValidates() throws Exception {

        final SettingsDto dto = new SettingsDto(
            FederalState.NONE,
            false,
            true,
            "-1",
            false,
            null,
            null,
            null,
            null
        );

        when(userSettingsProvider.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));

        doAnswer(invocationOnMock -> {
            final BindingResult errors = invocationOnMock.getArgument(1, BindingResult.class);
            errors.reject("something.is.fishy");
            return null;
        }).when(settingsDtoValidator).validate(eq(dto), any(BindingResult.class));

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "true")
            .param("lockTimeEntriesDaysInPast", "-1")
            .param("subtractBreakFromTimeEntryIsActive", "false")
        )
            .andExpect(status().isUnprocessableContent())
            .andExpect(view().name("settings/settings"));

        // only read, nothing persisted
        verify(settingsService).getAutomaticBreakDeductionSettings();
        verifyNoMoreInteractions(settingsService);
    }

    @Test
    void ensureUpdateSettingsPreviewDoesNotPersistAndUpdateSubtractBreakFromTimeEntryTimestamp() throws Exception {

        when(userSettingsProvider.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));

        final SettingsDto expectedSettingsDto = new SettingsDto(
            FederalState.NONE,
            false,
            true,
            "42",
            true,
            LocalDate.parse("2025-05-30"),
            null,
            null,
            null
        );

        perform(post("/settings")
            .param("preview", "")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "true")
            .param("lockTimeEntriesDaysInPast", "42")
            .param("subtractBreakFromTimeEntryIsActive", "true")
            .param("subtractBreakFromTimeEntryActiveDate", "2025-05-30")
        )
            .andExpect(status().isOk())
            .andExpect(model().attribute("settings", expectedSettingsDto))
            .andExpect(view().name("settings/settings"));

        // only read, nothing persisted
        verify(settingsService).getAutomaticBreakDeductionSettings();
        verifyNoMoreInteractions(settingsService);
    }

    @Test
    void ensureUpdateSettingsRedirectsToSettings() throws Exception {

        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "true")
            .param("lockTimeEntriesDaysInPast", "42")
            .param("subtractBreakFromTimeEntryIsActive", "true")
            .param("subtractBreakFromTimeEntryActiveDate", "2025-05-30")
        )
            .andExpect(flash().attributeCount(0))
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateFederalStateSettings(FederalState.NONE, false);
        verify(settingsService).updateLockTimeEntriesSettings(true, 42);
        verify(settingsService).updateSubtractBreakFromTimeEntrySettings(true, LocalDate.parse("2025-05-30").atStartOfDay().toInstant(UTC));
    }

    @Test
    void ensureUpdateSettingsSavesAutomaticBreakDeductionSettings() throws Exception {

        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "false")
            .param("automaticBreakDeductionIsActive", "true")
            .param("automaticBreakDeductionActiveDate", "2025-05-30")
            .param("breakViolationHintsActive", "true")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateAutomaticBreakDeductionSettings(true, LocalDate.parse("2025-05-30").atStartOfDay().toInstant(UTC), true);
    }

    @Test
    void ensureUpdateSettingsDisablesAutomaticBreakDeductionWhenParametersAreMissing() throws Exception {

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "false")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateAutomaticBreakDeductionSettings(false, null, false);
    }

    // fixed clock: 2025-05-30 in UTC
    private static final Instant ENABLED_YESTERDAY = Instant.parse("2025-05-29T00:00:00Z");
    private static final Instant ENABLED_TOMORROW = Instant.parse("2025-05-31T00:00:00Z");

    @Test
    void ensureGetSettingsMarksIrrevocableAutomaticBreakDeduction() throws Exception {

        when(settingsService.getFederalStateSettings()).thenReturn(new FederalStateSettings(FederalState.NONE, false));
        when(settingsService.getLockTimeEntriesSettings()).thenReturn(new LockTimeEntriesSettings(false, -1));
        when(settingsService.getAutomaticBreakDeductionSettings())
            .thenReturn(Optional.of(new AutomaticBreakDeductionSettings(true, Optional.of(ENABLED_YESTERDAY), false)));
        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        perform(get("/settings"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("automaticBreakDeductionIrrevocableSince", LocalDate.parse("2025-05-29")));
    }

    @Test
    void ensureGetSettingsDoesNotMarkAutomaticBreakDeductionBeforeItsDate() throws Exception {

        when(settingsService.getFederalStateSettings()).thenReturn(new FederalStateSettings(FederalState.NONE, false));
        when(settingsService.getLockTimeEntriesSettings()).thenReturn(new LockTimeEntriesSettings(false, -1));
        when(settingsService.getAutomaticBreakDeductionSettings())
            .thenReturn(Optional.of(new AutomaticBreakDeductionSettings(true, Optional.of(ENABLED_TOMORROW), false)));
        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        perform(get("/settings"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("automaticBreakDeductionIrrevocableSince", (Object) null));
    }

    @Test
    void ensureUpdateSettingsKeepsIrrevocableAutomaticBreakDeduction() throws Exception {

        when(settingsService.getAutomaticBreakDeductionSettings())
            .thenReturn(Optional.of(new AutomaticBreakDeductionSettings(true, Optional.of(ENABLED_YESTERDAY), false)));
        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        // the disabled checkbox and date are not submitted
        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "false")
            .param("breakViolationHintsActive", "true")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateAutomaticBreakDeductionSettings(true, ENABLED_YESTERDAY, true);
    }

    @Test
    void ensureUpdateSettingsIgnoresChangesOfIrrevocableAutomaticBreakDeduction() throws Exception {

        when(settingsService.getAutomaticBreakDeductionSettings())
            .thenReturn(Optional.of(new AutomaticBreakDeductionSettings(true, Optional.of(ENABLED_YESTERDAY), false)));
        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "false")
            .param("automaticBreakDeductionIsActive", "false")
            .param("automaticBreakDeductionActiveDate", "2025-06-30")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateAutomaticBreakDeductionSettings(true, ENABLED_YESTERDAY, false);
    }

    @Test
    void ensureUpdateSettingsDeactivatesAutomaticBreakDeductionBeforeItsDate() throws Exception {

        when(settingsService.getAutomaticBreakDeductionSettings())
            .thenReturn(Optional.of(new AutomaticBreakDeductionSettings(true, Optional.of(ENABLED_TOMORROW), false)));
        when(userSettingsProvider.zoneId()).thenReturn(UTC);

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "false")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateAutomaticBreakDeductionSettings(false, null, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1"})
    void ensureUpdateLockTimeSettingsWithDisabledLockingAndZeroOrPositiveDaysInPast(String daysInPast) throws Exception {

        perform(post("/settings")
            .param("federalState", "NONE")
            .param("worksOnPublicHoliday", "false")
            .param("lockingIsActive", "false")
            .param("lockTimeEntriesDaysInPast", daysInPast)
            .param("subtractBreakFromTimeEntryIsActive", "false")
        )
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/settings"));

        verify(settingsService).updateLockTimeEntriesSettings(false, Integer.parseInt(daysInPast));
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return standaloneSetup(sut)
            .addFilters(new SecurityContextHolderFilter(new HttpSessionSecurityContextRepository()))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build()
            .perform(builder);
    }
}
