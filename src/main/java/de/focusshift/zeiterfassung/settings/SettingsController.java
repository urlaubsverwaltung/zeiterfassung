package de.focusshift.zeiterfassung.settings;

import de.focus_shift.launchpad.api.HasLaunchpad;
import de.focusshift.zeiterfassung.search.HasUserSearch;
import de.focusshift.zeiterfassung.search.UserSearchViewHelper;
import de.focusshift.zeiterfassung.security.CurrentUser;
import de.focusshift.zeiterfassung.security.oidc.CurrentOidcUser;
import de.focusshift.zeiterfassung.timeclock.HasTimeClock;
import de.focusshift.zeiterfassung.user.UserSettingsProvider;
import jakarta.annotation.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

import static de.focusshift.zeiterfassung.search.UserSearchViewHelper.USER_SEARCH_QUERY_PARAM;
import static de.focusshift.zeiterfassung.settings.FederalStateSelectDtoFactory.federalStateSelectDto;
import static de.focusshift.zeiterfassung.web.HotwiredTurboConstants.TURBO_FRAME_HEADER;
import static java.lang.Boolean.TRUE;
import static java.util.Objects.requireNonNullElse;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;

@Controller
@RequestMapping("/settings")
@PreAuthorize("hasAnyAuthority('ZEITERFASSUNG_WORKING_TIME_EDIT_GLOBAL', 'ZEITERFASSUNG_SETTINGS_GLOBAL')")
class SettingsController implements HasLaunchpad, HasTimeClock, HasUserSearch {

    private static final String ATTRIBUTE_NAME_SETTINGS = "settings";

    private final SettingsService settingsService;
    private final SettingsDtoValidator settingsDtoValidator;
    private final UserSettingsProvider userSettingsProvider;
    private final UserSearchViewHelper userSearchViewHelper;
    private final Clock clock;

    SettingsController(
        SettingsService settingsService,
        SettingsDtoValidator settingsDtoValidator,
        UserSettingsProvider userSettingsProvider,
        UserSearchViewHelper userSearchViewHelper,
        Clock clock
    ) {
        this.settingsService = settingsService;
        this.settingsDtoValidator = settingsDtoValidator;
        this.userSettingsProvider = userSettingsProvider;
        this.userSearchViewHelper = userSearchViewHelper;
        this.clock = clock;
    }

    @GetMapping
    String getSettings(Model model, Locale locale) {

        final FederalStateSettings federalStateSettings = settingsService.getFederalStateSettings();
        final LockTimeEntriesSettings lockTimeEntriesSettings = settingsService.getLockTimeEntriesSettings();
        final Optional<SubtractBreakFromTimeEntrySettings> subtractBreakFromTimeEntrySettings = settingsService.getSubtractBreakFromTimeEntrySettings();
        final AutomaticBreakDeductionSettings automaticBreakDeductionSettings = settingsService.getAutomaticBreakDeductionSettings()
            .orElse(AutomaticBreakDeductionSettings.DISABLED);
        final SettingsDto settingsDto = toSettingsDto(federalStateSettings, lockTimeEntriesSettings, subtractBreakFromTimeEntrySettings.orElse(null), automaticBreakDeductionSettings);

        prepareModel(model, locale, settingsDto, irrevocableAutomaticBreakDeduction());

        return "settings/settings";
    }

    @PostMapping
    ModelAndView saveSettings(
        @ModelAttribute(ATTRIBUTE_NAME_SETTINGS) SettingsDto settingsDto,
        BindingResult bindingResult,
        @RequestParam(name = "preview", required = false) Optional<String> preview,
        Model model,
        Locale locale
    ) {

        // activation and date of an irrevocable deduction are not part of the form anymore, they are kept as they are
        final Optional<AutomaticBreakDeductionSettings> irrevocableAutomaticBreakDeduction = irrevocableAutomaticBreakDeduction();

        settingsDtoValidator.validate(settingsDto, bindingResult);

        final Boolean subtractBreakFromTimeEntryIsActive = settingsDto.subtractBreakFromTimeEntryIsActive();

        if (preview.isPresent()) {
            prepareModel(model, locale, settingsDto, irrevocableAutomaticBreakDeduction);
            return new ModelAndView("settings/settings", model.asMap(), OK);
        }

        if (bindingResult.hasErrors()) {
            prepareModel(model, locale, settingsDto, irrevocableAutomaticBreakDeduction);
            return new ModelAndView("settings/settings", model.asMap(), UNPROCESSABLE_CONTENT);
        }

        settingsService.updateFederalStateSettings(settingsDto.federalState(), settingsDto.worksOnPublicHoliday());

        final int lockTimeEntriesDaysInPast = requireNonNullElse(settingsDto.lockTimeEntriesDaysInPastAsNumber(), -1);
        settingsService.updateLockTimeEntriesSettings(settingsDto.lockingIsActive(), lockTimeEntriesDaysInPast);

        if (subtractBreakFromTimeEntryIsActive != null) {
            final LocalDate date = settingsDto.subtractBreakFromTimeEntryActiveDate();

            final Instant timestamp;
            if (date == null) {
                timestamp = null;
            } else {
                final ZoneId zoneId = userSettingsProvider.zoneId();
                timestamp = date.atStartOfDay(zoneId).toInstant();
            }

            settingsService.updateSubtractBreakFromTimeEntrySettings(subtractBreakFromTimeEntryIsActive, timestamp);
        }

        final boolean breakViolationHintsActive = TRUE.equals(settingsDto.breakViolationHintsActive());
        if (irrevocableAutomaticBreakDeduction.isPresent()) {
            final AutomaticBreakDeductionSettings irrevocable = irrevocableAutomaticBreakDeduction.get();
            settingsService.updateAutomaticBreakDeductionSettings(true, irrevocable.enabledTimestamp().orElseThrow(), breakViolationHintsActive);
        } else {
            final LocalDate automaticBreakDeductionDate = settingsDto.automaticBreakDeductionActiveDate();
            final Instant automaticBreakDeductionTimestamp = automaticBreakDeductionDate == null
                ? null
                : automaticBreakDeductionDate.atStartOfDay(userSettingsProvider.zoneId()).toInstant();
            settingsService.updateAutomaticBreakDeductionSettings(
                TRUE.equals(settingsDto.automaticBreakDeductionIsActive()),
                automaticBreakDeductionTimestamp,
                breakViolationHintsActive
            );
        }

        return new ModelAndView("redirect:/settings");
    }

    @GetMapping(params = USER_SEARCH_QUERY_PARAM, headers = TURBO_FRAME_HEADER)
    ModelAndView userSearchFragment(@RequestParam(USER_SEARCH_QUERY_PARAM) String query, @CurrentUser CurrentOidcUser currentUser, Model model) {
        return userSearchViewHelper.getSuggestionFragment(query, currentUser, model,
            suggestion -> {
                if (suggestion.userIdComposite().equals(currentUser.getUserIdComposite())) {
                    return "/timeentries";
                } else {
                    return "/timeentries/users/%s".formatted(suggestion.userLocalId().value());
                }
            }
        );
    }

    /**
     * @return the automatic break deduction settings, when activation and date cannot be changed anymore
     */
    private Optional<AutomaticBreakDeductionSettings> irrevocableAutomaticBreakDeduction() {
        return settingsService.getAutomaticBreakDeductionSettings()
            .filter(AutomaticBreakDeductionSettings::active)
            .filter(settings -> {
                final ZoneId zoneId = userSettingsProvider.zoneId();
                return settings.isIrrevocable(LocalDate.now(clock.withZone(zoneId)), zoneId);
            });
    }

    private void prepareModel(Model model, Locale locale, SettingsDto settingsDto,
                              Optional<AutomaticBreakDeductionSettings> irrevocableAutomaticBreakDeduction) {
        model.addAttribute(ATTRIBUTE_NAME_SETTINGS, settingsDto);
        model.addAttribute("automaticBreakDeductionIrrevocableSince", irrevocableAutomaticBreakDeduction
            .flatMap(settings -> settings.enabledDate(userSettingsProvider.zoneId()))
            .orElse(null));
        model.addAttribute("federalStateSelect", federalStateSelectDto(settingsDto.federalState()));
        model.addAttribute("timeslotLockedExampleDate", getTimeslotLockedExampleDate(settingsDto, locale));
    }

    private SettingsDto toSettingsDto(
        FederalStateSettings federalStateSettings,
        LockTimeEntriesSettings lockTimeEntriesSettings,
        @Nullable SubtractBreakFromTimeEntrySettings subtractBreakFromTimeEntrySettings,
        AutomaticBreakDeductionSettings automaticBreakDeductionSettings
    ) {

        final ZoneId userZoneId = userSettingsProvider.zoneId();

        final int lockTimeEntriesDaysInPast = lockTimeEntriesSettings.lockTimeEntriesDaysInPast();

        final Boolean subtractBreakFromTimeEntryIsActive = subtractBreakFromTimeEntrySettings == null
            ? null
            : subtractBreakFromTimeEntrySettings.subtractBreakFromTimeEntryIsActive();

        final LocalDate subtractBreakFromTimeEntryIsActiveDate = subtractBreakFromTimeEntrySettings == null
            ? null
            : subtractBreakFromTimeEntrySettings.timestampAsLocalDate(userZoneId).orElse(null);

        return new SettingsDto(
            federalStateSettings.federalState(),
            federalStateSettings.worksOnPublicHoliday(),
            lockTimeEntriesSettings.lockingIsActive(),
            lockTimeEntriesDaysInPast > -1 ? String.valueOf(lockTimeEntriesDaysInPast) : null,
            subtractBreakFromTimeEntryIsActive,
            subtractBreakFromTimeEntryIsActiveDate,
            automaticBreakDeductionSettings.active(),
            automaticBreakDeductionSettings.enabledDate(userZoneId).orElse(null),
            automaticBreakDeductionSettings.violationHintsActive()
        );
    }

    private String getTimeslotLockedExampleDate(SettingsDto settingsDto, Locale locale) {

        final int lockedDaysInPast = requireNonNullElse(settingsDto.lockTimeEntriesDaysInPastAsNumber(), -1);

        final ZoneId userZoneId = userSettingsProvider.zoneId();
        final LocalDate today = LocalDate.now(clock.withZone(userZoneId));
        return today.minusDays(lockedDaysInPast + 1L).format(DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", locale));
    }
}
