package de.focusshift.zeiterfassung.timeentry;

import de.focus_shift.launchpad.api.HasLaunchpad;
import de.focusshift.zeiterfassung.search.HasUserSearch;
import de.focusshift.zeiterfassung.search.UserSearchViewHelper;
import de.focusshift.zeiterfassung.security.CurrentUser;
import de.focusshift.zeiterfassung.security.oidc.CurrentOidcUser;
import de.focusshift.zeiterfassung.timeclock.HasTimeClock;
import de.focusshift.zeiterfassung.user.DateFormatter;
import de.focusshift.zeiterfassung.user.MonthFormat;
import de.focusshift.zeiterfassung.user.UserDateService;
import de.focusshift.zeiterfassung.user.UserSettingsProvider;
import de.focusshift.zeiterfassung.user.YearFormat;
import de.focusshift.zeiterfassung.usermanagement.User;
import de.focusshift.zeiterfassung.usermanagement.UserLocalId;
import de.focusshift.zeiterfassung.usermanagement.UserManagementService;
import de.focusshift.zeiterfassung.web.NotFoundException;
import de.focusshift.zeiterfassung.workduration.BreakViolationHint;
import jakarta.annotation.Nullable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.view.RedirectView;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static de.focusshift.zeiterfassung.search.UserSearchViewHelper.USER_SEARCH_QUERY_PARAM;
import static de.focusshift.zeiterfassung.security.SecurityRole.ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL;
import static de.focusshift.zeiterfassung.timeentry.TimeEntryViewHelper.TIME_ENTRY_MODEL_NAME;
import static de.focusshift.zeiterfassung.web.HotwiredTurboConstants.TURBO_FRAME_HEADER;
import static java.lang.invoke.MethodHandles.lookup;
import static java.time.Month.JUNE;
import static java.util.Locale.GERMANY;
import static java.util.Objects.requireNonNullElse;
import static org.slf4j.LoggerFactory.getLogger;
import static org.springframework.util.StringUtils.hasText;
import static org.springframework.web.servlet.mvc.method.annotation.MvcUriComponentsBuilder.fromMethodCall;
import static org.springframework.web.servlet.mvc.method.annotation.MvcUriComponentsBuilder.on;

@Controller
class TimeEntryController implements HasTimeClock, HasLaunchpad, HasUserSearch {

    private static final String IS_REDIRECTED = "isRedirected";

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final TimeEntryService timeEntryService;
    private final TimeEntryDayService timeEntryDayService;
    private final UserManagementService userManagementService;
    private final UserSettingsProvider userSettingsProvider;
    private final TimeEntryLockService timeEntryLockService;
    private final DateFormatter dateFormatter;
    private final TimeEntryViewHelper viewHelper;
    private final UserSearchViewHelper userSearchViewHelper;
    private final UserDateService userDateService;

    TimeEntryController(
        TimeEntryService timeEntryService,
        TimeEntryDayService timeEntryDayService,
        UserManagementService userManagementService,
        UserSettingsProvider userSettingsProvider,
        TimeEntryLockService timeEntryLockService,
        DateFormatter dateFormatter,
        TimeEntryViewHelper viewHelper,
        UserSearchViewHelper userSearchViewHelper,
        UserDateService userDateService
    ) {
        this.timeEntryService = timeEntryService;
        this.timeEntryDayService = timeEntryDayService;
        this.userManagementService = userManagementService;
        this.userSettingsProvider = userSettingsProvider;
        this.timeEntryLockService = timeEntryLockService;
        this.dateFormatter = dateFormatter;
        this.viewHelper = viewHelper;
        this.userSearchViewHelper = userSearchViewHelper;
        this.userDateService = userDateService;
    }

    @GetMapping("/timeentries")
    public ModelAndView timeEntries(@RequestParam(value = "year", required = false) Integer year,
                                    @RequestParam(value = "week", required = false) Integer weekOfYear,
                                    @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
                                    Model model, Locale locale, @CurrentUser CurrentOidcUser currentUser) {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        final YearAndWeek yearAndWeek = yearAndWeek(year, weekOfYear);
        return prepareTimeEntriesForYearAndWeekOfYear(yearAndWeek, currentUserLocalId, currentUser, model, locale, turboFrame);
    }

    @GetMapping("/timeentries/users/{ownerLocalIdValue}")
    public ModelAndView otherTimeEntries(@PathVariable Long ownerLocalIdValue,
                                         @RequestParam(value = "year", required = false) Integer year,
                                         @RequestParam(value = "week", required = false) Integer weekOfYear,
                                         @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
                                         Model model, Locale locale, @CurrentUser CurrentOidcUser currentUser) {

        assertTimeEntryAccess(currentUser, ownerLocalIdValue);

        final YearAndWeek yearAndWeek = yearAndWeek(year, weekOfYear);
        final UserLocalId ownerUserLocalId = new UserLocalId(ownerLocalIdValue);
        prepareViewedUser(model, ownerUserLocalId);

        return prepareTimeEntriesForYearAndWeekOfYear(yearAndWeek, ownerUserLocalId, currentUser, model, locale, turboFrame);
    }

    private ModelAndView prepareTimeEntriesForYearAndWeekOfYear(YearAndWeek yearAndWeek, UserLocalId ownerLocalId, CurrentOidcUser currentUser, Model model, Locale locale, String turboFrame) {

        if (!model.containsAttribute(IS_REDIRECTED) && "frame-time-entry-weeks".equals(turboFrame)) {
            prepareTimeEntriesForYearAndWeekOfYear(yearAndWeek, ownerLocalId, model, locale, currentUser);
            model.addAttribute("turboStreamsEnabled", true);
            return new ModelAndView("timeentries/index::#frame-time-entry-weeks");
        } else {
            return prepareTimeEntriesForYearAndWeekOfYear(yearAndWeek, ownerLocalId, model, locale, currentUser);
        }
    }

    private ModelAndView prepareTimeEntriesForYearAndWeekOfYear(YearAndWeek yearAndWeek, UserLocalId ownerLocalId, Model model, Locale locale, CurrentOidcUser currentUser) {

        final TimeEntryDTO timeEntryDTO = new TimeEntryDTO(userDateService.today());

        viewHelper.addTimeEntryToModel(model, timeEntryDTO);
        addTimeEntryWeeksPageToModel(yearAndWeek, model, ownerLocalId, locale, currentUser);

        return new ModelAndView("timeentries/index");
    }

    @PostMapping("/timeentries")
    public String createTimeEntry(
        @Valid @ModelAttribute(name = TIME_ENTRY_MODEL_NAME) TimeEntryDTO timeEntryDTO,
        BindingResult bindingResult,
        Model model, Locale locale,
        RedirectAttributes redirectAttributes,
        @CurrentUser CurrentOidcUser currentUser,
        HttpServletRequest request
    ) throws InvalidTimeEntryException {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        LOG.info("User {} wants to create a new timeEntry.", currentUserLocalId);

        handleCreateTimeEntry(currentUserLocalId, timeEntryDTO, bindingResult, currentUser, model, locale, redirectAttributes);

        if (bindingResult.hasErrors()) {
            LOG.info("Could not create timeEntry due to errors. Rendering timeentries page.");
            return "timeentries/index";
        }

        final String url = request.getHeader("referer");
        LOG.info("Created new timeEntry. Redirecting to {}", url);
        return "redirect:" + url;
    }

    @PostMapping("/timeentries/users/{ownerLocalIdValue}")
    public String userCreateTimeEntry(@PathVariable Long ownerLocalIdValue,
                                      @Valid @ModelAttribute(TIME_ENTRY_MODEL_NAME) TimeEntryDTO timeEntryDTO, BindingResult bindingResult,
                                      @CurrentUser CurrentOidcUser currentUser,
                                      RedirectAttributes redirectAttributes,
                                      Model model, Locale locale) {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        final UserLocalId ownerLocalId = new UserLocalId(ownerLocalIdValue);
        LOG.info("User {} wants to create a new timeEntry for user {}", currentUserLocalId, ownerLocalId);

        assertTimeEntryAccess(currentUser, ownerLocalIdValue);
        handleCreateTimeEntry(ownerLocalId, timeEntryDTO, bindingResult, currentUser, model, locale, redirectAttributes);

        if (bindingResult.hasErrors()) {
            LOG.info("Could not create timeEntry for user {} due to errors. Rendering timeentries page.", ownerLocalId);
            return "timeentries/index";
        }

        final String userTimeEntriesUri = fromMethodCall(on(TimeEntryController.class)
            .otherTimeEntries(ownerLocalIdValue, null, null, null, model, locale, currentUser))
            .build().toUriString();

        LOG.info("User {} created new timeEntry for user {}. Redirecting to {}.", currentUserLocalId, ownerLocalId, userTimeEntriesUri);
        return "redirect:" + userTimeEntriesUri;
    }

    private void handleCreateTimeEntry(UserLocalId ownerLocalId, TimeEntryDTO timeEntryDto, BindingResult bindingResult,
                                       CurrentOidcUser currentUser,
                                       Model model, Locale locale, RedirectAttributes redirectAttributes) {

        if (timeEntryDto.getId() != null) {
            throw new IllegalStateException("Expected timeEntry id not to be defined but has value. Did you meant to update the time entry?");
        }

        final int year;
        final int weekOfYear;

        try {
            final YearAndWeek yearAndWeek = weekOf(timeEntryDto.getDate());
            year = yearAndWeek.year();
            weekOfYear = yearAndWeek.week();
        } catch (NullPointerException exception) {
            throw new InvalidTimeEntryException("Invalid timeEntry. Expected date to be set.");
        }

        viewHelper.createTimeEntry(ownerLocalId, timeEntryDto, bindingResult, currentUser);

        if (bindingResult.hasErrors()) {
            final YearAndWeek yearAndWeek = yearAndWeek(year, weekOfYear);
            addTimeEntryWeeksPageToModel(yearAndWeek, model, ownerLocalId, locale, currentUser);
            viewHelper.handleCrudTimeEntryErrors(timeEntryDto, bindingResult, model, redirectAttributes);
        }
    }

    @PostMapping(value = "/timeentries/{timeEntryIdValue}")
    public ModelAndView updateTimeEntry(
        @PathVariable Long timeEntryIdValue,
        @Valid @ModelAttribute(name = TIME_ENTRY_MODEL_NAME) TimeEntryDTO timeEntryDTO,
        BindingResult bindingResult,
        @CurrentUser CurrentOidcUser currentUser,
        @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
        Model model, Locale locale,
        RedirectAttributes redirectAttributes,
        HttpServletRequest request
    ) throws InvalidTimeEntryException {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        LOG.info("User {} wants to update timeEntry {}.", currentUserLocalId, timeEntryIdValue);

        assertTimeEntryIdMatches(timeEntryIdValue, timeEntryDTO);

        return updateTimeEntry(currentUser, timeEntryDTO, bindingResult, model, locale, redirectAttributes,
            turboFrame, request);
    }

    @PostMapping(value = "/timeentries/users/{ownerLocalIdValue}/timeentry/{timeEntryIdValue}")
    public ModelAndView userUpdateTimeEntry(
        @PathVariable Long timeEntryIdValue,
        @PathVariable Long ownerLocalIdValue,
        @Valid @ModelAttribute(name = TIME_ENTRY_MODEL_NAME) TimeEntryDTO timeEntryDTO,
        BindingResult bindingResult,
        @CurrentUser CurrentOidcUser currentUser,
        @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
        Model model, Locale locale,
        RedirectAttributes redirectAttributes,
        HttpServletRequest request
    ) throws InvalidTimeEntryException {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        final UserLocalId ownerLocalId = new UserLocalId(ownerLocalIdValue);
        LOG.info("User {} wants to update timeEntry {} of user {}.", currentUserLocalId, timeEntryIdValue, ownerLocalId);

        assertTimeEntryAccess(currentUser, ownerLocalIdValue);
        assertTimeEntryIdMatches(timeEntryIdValue, timeEntryDTO);

        final TimeEntryId timeEntryId = new TimeEntryId(timeEntryIdValue);
        final TimeEntry timeEntry = timeEntryService.findTimeEntry(timeEntryId)
            .orElseThrow(() -> new TimeEntryNotFoundException(timeEntryId));

        assertTimeEntryOwner(timeEntry, ownerLocalId);

        return updateTimeEntry(currentUser, timeEntryDTO, bindingResult, model, locale, redirectAttributes, turboFrame, request);
    }

    private static void assertTimeEntryIdMatches(Long timeEntryIdValue, TimeEntryDTO timeEntryDTO) {
        if (!timeEntryIdValue.equals(timeEntryDTO.getId())) {
            throw new InvalidTimeEntryException("Invalid timeEntry. Expected id %s but was %s.".formatted(timeEntryIdValue, timeEntryDTO.getId()));
        }
    }

    private void assertTimeEntryNotLocked(CurrentOidcUser currentUser, TimeEntry timeEntry) {
        if (timeEntryLockService.isLocked(timeEntry.start())
            && !timeEntryLockService.isUserAllowedToBypassLock(currentUser.getRoles())) {
            throw new AccessDeniedException("You are not allowed to delete the locked timeEntry %s.".formatted(timeEntry.id().value()));
        }
    }

    private static void assertTimeEntryOwner(TimeEntry timeEntry, UserLocalId ownerLocalId) {
        if (!timeEntry.userIdComposite().localId().equals(ownerLocalId)) {
            throw new NotFoundException("Could not find timeEntry %s of user %s.".formatted(timeEntry.id().value(), ownerLocalId.value()));
        }
    }

    private ModelAndView updateTimeEntry(CurrentOidcUser currentUser, TimeEntryDTO timeEntryDTO, BindingResult bindingResult,
                                         Model model, Locale locale, RedirectAttributes redirectAttributes,
                                         String turboFrame, HttpServletRequest request) {

        final int year;
        final int weekOfYear;

        try {
            final YearAndWeek yearAndWeek = weekOf(timeEntryDTO.getDate());
            year = yearAndWeek.year();
            weekOfYear = yearAndWeek.week();
        } catch (NullPointerException exception) {
            throw new InvalidTimeEntryException("invalid time entry. date must be set.");
        }

        final Long timeEntryId = timeEntryDTO.getId();

        final TimeEntry previousTimeEntry = viewHelper.updateTimeEntryAndGetPrevious(currentUser, timeEntryDTO, bindingResult, model, redirectAttributes);
        final UserLocalId ownerLocalId = previousTimeEntry.userIdComposite().localId();
        final LocalDate previousDate = previousTimeEntry.start().toLocalDate();

        if (hasText(turboFrame)) {
            if (bindingResult.hasErrors()) {
                LOG.info("Could not update timeEntry {} due to constraint violation errors. Rendering turbo frame.", timeEntryId);
                model.addAttribute("turboEditedTimeEntry", timeEntryDTO);
            } else {
                LOG.info("Updated timeEntry {}. Rendering turbo frame.", timeEntryId);
                final TimeEntryWeekPage entryWeekPage = timeEntryDayService.getEntryWeekPage(ownerLocalId, year, weekOfYear);
                final TimeEntryDay timeEntryDay = entryWeekPage.timeEntryWeek().days()
                    .stream()
                    .filter(day -> day.date().equals(timeEntryDTO.getDate()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("expected a day"));

                final TimeEntryWeek timeEntryWeek = entryWeekPage.timeEntryWeek();

                if (!previousDate.equals(timeEntryDTO.getDate())) {
                    LOG.info("Date of timeEntry {} changed. Rendering affected weeks.", timeEntryId);
                    addEditedWeeksToModel(timeEntryWeek, previousDate, ownerLocalId, model, locale, currentUser);
                    return new ModelAndView("timeentries/index::#frame-time-entry");
                }

                final TimeEntry editedTimeEntry = timeEntryDay.timeEntries().stream()
                    .filter(entry -> entry.id().value().equals(timeEntryId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("could not find edited timeEntry=%s".formatted(timeEntryId)));

                final boolean allowedToBypass = timeEntryLockService.isUserAllowedToBypassLock(currentUser.getRoles());
                final boolean isAllowedToEdit = allowedToBypass || !timeEntryDay.locked();
                final TimeEntryDayDto day = TimeEntryDayDto.builder().isAllowedToEdit(isAllowedToEdit).build();

                model.addAttribute("turboEditedWeek", toTimeEntryWeekDto(timeEntryWeek, locale, currentUser));
                model.addAttribute("turboEditedDay", toTimeEntryDayDto(timeEntryDay, locale, currentUser));
                model.addAttribute("turboEditedTimeEntry", viewHelper.toTimeEntryDto(editedTimeEntry));
                model.addAttribute("day", day);
            }
            return new ModelAndView("timeentries/index::#frame-time-entry");
        } else {
            if (bindingResult.hasErrors()) {
                final YearAndWeek yearAndWeek = yearAndWeek(year, weekOfYear);
                addTimeEntryWeeksPageToModel(yearAndWeek, model, ownerLocalId, locale, currentUser);
                LOG.info("Could not update timeEntry {} due to constraint violoation errors. Rendering timeentries page.", timeEntryId);
                return new ModelAndView("timeentries/index");
            } else {
                final String url = request.getHeader("referer");
                LOG.info("Updated timeEntry {}. Redirecting to {}", timeEntryId, url);
                return new ModelAndView("redirect:" + url);
            }
        }
    }

    // the week the time entry moved to and, if it is another one, the week it left
    private void addEditedWeeksToModel(TimeEntryWeek timeEntryWeek, LocalDate previousDate, UserLocalId ownerLocalId, Model model, Locale locale, CurrentOidcUser currentUser) {
        final List<TimeEntryWeekDto> editedWeeks = new ArrayList<>();
        editedWeeks.add(toTimeEntryWeekDto(timeEntryWeek, locale, currentUser));
        final YearAndWeek previousYearAndWeek = weekOf(previousDate);
        if (!previousYearAndWeek.equals(weekOf(timeEntryWeek.firstDateOfWeek()))) {
            final TimeEntryWeek previousWeek = timeEntryDayService.getEntryWeekPage(ownerLocalId,
                previousYearAndWeek.year(), previousYearAndWeek.week()).timeEntryWeek();
            editedWeeks.add(toTimeEntryWeekDto(previousWeek, locale, currentUser));
        }
        model.addAttribute("turboEditedWeeks", editedWeeks);
    }

    @PostMapping(value = "/timeentries/{timeEntryIdValue}", params = "delete")
    public String deleteTimeEntry(@PathVariable Long timeEntryIdValue,
                                  @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
                                  Model model, Locale locale, @CurrentUser CurrentOidcUser currentUser) {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        LOG.info("User {} wants to delete timeEntry {}", currentUserLocalId, timeEntryIdValue);

        final TimeEntryId timeEntryId = new TimeEntryId(timeEntryIdValue);
        final TimeEntry timeEntry = timeEntryService.findTimeEntry(timeEntryId)
            .orElseThrow(() -> new TimeEntryNotFoundException(timeEntryId));

        final UserLocalId ownerLocalId = timeEntry.userIdComposite().localId();
        final boolean isOwner = ownerLocalId.equals(currentUserLocalId);
        final boolean allowedToEdit = currentUser.hasRole(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL);
        if (!allowedToEdit && !isOwner) {
            throw new AccessDeniedException("You are not allowed to delete timeEntry %s.".formatted(timeEntryIdValue));
        }

        assertTimeEntryNotLocked(currentUser, timeEntry);

        timeEntryService.deleteTimeEntry(timeEntryId);

        final YearAndWeek timeEntryWeek = weekOf(timeEntry.start().toLocalDate());
        final int year = timeEntryWeek.year();
        final int weekOfYear = timeEntryWeek.week();

        if (hasText(turboFrame)) {
            LOG.info("Successfully deleted timeEntry {}. Rendering turboFrame section.", timeEntryId);
            final YearAndWeek yearAndWeek = yearAndWeek(year, weekOfYear);
            prepareTimeEntryDeletedModel(model, locale, timeEntry, yearAndWeek, currentUser);
            return "timeentries/index::#" + turboFrame;
        } else {
            final String url = "/timeentries?year=%d&week=%d".formatted(year, weekOfYear);
            LOG.info("Successfully deleted timeEntry {}. Redirecting to {}.", timeEntryId, url);
            return "redirect:" + url;
        }
    }

    @PostMapping(value = "/timeentries/users/{ownerLocalIdValue}/timeentry/{timeEntryIdValue}", params = "delete")
    public ModelAndView userDeleteTimeEntry(@PathVariable Long ownerLocalIdValue,
                                            @PathVariable Long timeEntryIdValue,
                                            @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
                                            Model model, Locale locale, @CurrentUser CurrentOidcUser currentUser) {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        LOG.info("User {} wants to delete timeEntry {} of user {}", currentUserLocalId, timeEntryIdValue, ownerLocalIdValue);

        final TimeEntryId timeEntryId = new TimeEntryId(timeEntryIdValue);
        final TimeEntry timeEntry = timeEntryService.findTimeEntry(timeEntryId)
            .orElseThrow(() -> new TimeEntryNotFoundException(timeEntryId));

        assertTimeEntryAccess(currentUser, timeEntry);
        assertTimeEntryOwner(timeEntry, new UserLocalId(ownerLocalIdValue));
        assertTimeEntryNotLocked(currentUser, timeEntry);

        final UserLocalId ownerLocalId = timeEntry.userIdComposite().localId();

        timeEntryService.deleteTimeEntry(timeEntryId);

        final YearAndWeek timeEntryWeek = weekOf(timeEntry.start().toLocalDate());
        final int year = timeEntryWeek.year();
        final int weekOfYear = timeEntryWeek.week();

        if (hasText(turboFrame)) {
            LOG.info("User {} deleted timeEntry {} of user {}. Rendering turboFrame section.", currentUserLocalId, timeEntryId, ownerLocalId);
            final YearAndWeek yearAndWeek = yearAndWeek(year, weekOfYear);
            prepareViewedUser(model, ownerLocalId);
            prepareTimeEntryDeletedModel(model, locale, timeEntry, yearAndWeek, currentUser);
            return new ModelAndView("timeentries/index::#" + turboFrame);
        }

        final String userTimeEntriesUri = fromMethodCall(on(TimeEntryController.class)
            .otherTimeEntries(ownerLocalIdValue, year, weekOfYear, null, model, locale, currentUser))
            .build().toUriString();

        LOG.info("User {} deleted timeEntry {} of user {}. Redirecting to {}.", currentUserLocalId, timeEntryId, ownerLocalId, userTimeEntriesUri);
        return new ModelAndView(new RedirectView(userTimeEntriesUri));
    }

    @GetMapping(value = {"/timeentries", "/timeentries/users/{ownerLocalIdValue}"}, params = USER_SEARCH_QUERY_PARAM, headers = TURBO_FRAME_HEADER)
    ModelAndView userSearchFragment(@PathVariable(required = false) Long ownerLocalIdValue,
                                    @RequestParam(USER_SEARCH_QUERY_PARAM) String query,
                                    Model model, @CurrentUser CurrentOidcUser currentUser) {

        if (ownerLocalIdValue != null) {
            assertTimeEntryAccess(currentUser, ownerLocalIdValue);
        }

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

    private void prepareViewedUser(Model model, UserLocalId userLocalId) {
        final User viewedUser = findUser(userLocalId);
        model.addAttribute("viewedUser", toViewedUserDto(viewedUser));
    }

    private void prepareTimeEntryDeletedModel(Model model, Locale locale, TimeEntry timeEntry, YearAndWeek yearAndWeek, CurrentOidcUser currentUser) {

        final Integer year = yearAndWeek.year();
        final Integer weekOfYear = yearAndWeek.week();

        final UserLocalId ownerLocalId = timeEntry.userIdComposite().localId();
        final TimeEntryWeekPage entryWeekPage = timeEntryDayService.getEntryWeekPage(ownerLocalId, year, weekOfYear);

        final Optional<TimeEntryDay> timeEntryDay = entryWeekPage.timeEntryWeek().days()
            .stream()
            .filter(day -> day.date().equals(timeEntry.start().toLocalDate()))
            .findFirst();

        final TimeEntryWeek timeEntryWeek = entryWeekPage.timeEntryWeek();

        addTimeEntryWeeksPageToModel(yearAndWeek, model, ownerLocalId, locale, currentUser);

        model.addAttribute("turboEditedWeek", toTimeEntryWeekDto(timeEntryWeek, locale, currentUser));
        model.addAttribute("turboEditedDay", timeEntryDay.map(entry -> toTimeEntryDayDto(entry, locale, currentUser)).orElse(null));
        model.addAttribute("turboDeletedTimeEntry", viewHelper.toTimeEntryDto(timeEntry));
    }

    private void assertTimeEntryAccess(CurrentOidcUser currentUser, TimeEntry timeEntry) {

        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        final UserLocalId ownerUserLocalId = timeEntry.userIdComposite().localId();

        final boolean isOwner = ownerUserLocalId.equals(currentUserLocalId);
        final boolean allowedToEdit = currentUser.hasRole(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL);

        if (!isOwner && !allowedToEdit) {
            throw new AccessDeniedException("You are not allowed to access timeentries of user %d".formatted(ownerUserLocalId.value()));
        }
    }

    private void assertTimeEntryAccess(CurrentOidcUser currentUser, Long ownerLocalIdValue) {
        final UserLocalId currentUserLocalId = currentUser.getUserIdComposite().localId();
        if (!ownerLocalIdValue.equals(currentUserLocalId.value()) && !currentUser.hasRole(ZEITERFASSUNG_TIME_ENTRY_EDIT_ALL)) {
            throw new AccessDeniedException("You are not allowed to access timeentries of user " + ownerLocalIdValue);
        }
    }
    private User findUser(UserLocalId userLocalId) {
        return userManagementService.findUserByLocalId(userLocalId)
            .orElseThrow(() -> new NotFoundException("could not find user " + userLocalId));
    }

    private void addTimeEntryWeeksPageToModel(YearAndWeek yearAndWeek, Model model, UserLocalId ownerLocalId, Locale locale, CurrentOidcUser currentUser) {

        final Integer year = yearAndWeek.year();
        final Integer weekOfYear = yearAndWeek.week();

        final TimeEntryWeekPage entryWeekPage = timeEntryDayService.getEntryWeekPage(ownerLocalId, year, weekOfYear);
        final TimeEntryWeekDto timeEntryWeekDto = toTimeEntryWeekDto(entryWeekPage.timeEntryWeek(), locale, currentUser);

        final int futureYear = lastWeekOfYear(year) == weekOfYear ? year + 1 : year;
        // using weekOfYear=1 instead of 0 since we need startOfWeek (monday). 0 could be .../friday/saturday/sunday
        final int futureWeekOfYear = futureYear == year ? weekOfYear + 1 : 1;

        final int pastYear = weekOfYear == 1 ? year - 1 : year;
        final int pastWeekOfYear = weekOfYear == 1 ? lastWeekOfYear(pastYear) : weekOfYear - 1;

        final TimeEntryWeeksPageDto paginationDto = new TimeEntryWeeksPageDto(
            futureYear,
            futureWeekOfYear,
            pastYear,
            pastWeekOfYear,
            timeEntryWeekDto,
            entryWeekPage.totalTimeEntries());

        model.addAttribute("timeEntryWeeksPage", paginationDto);
    }

    private YearAndWeek yearAndWeek(@Nullable Integer year, @Nullable Integer weekOfYear) {

        if (year != null && weekOfYear != null) {
            return new YearAndWeek(year, weekOfYear);
        }

        final YearAndWeek today = weekOf(userDateService.today());
        return new YearAndWeek(requireNonNullElse(year, today.year()), requireNonNullElse(weekOfYear, today.week()));
    }

    private record YearAndWeek(Integer year, Integer week) {
    }

    private TimeEntryWeekDto toTimeEntryWeekDto(TimeEntryWeek timeEntryWeek, Locale locale, CurrentOidcUser currentUser) {

        final LocalDate firstDateOfWeek = timeEntryWeek.firstDateOfWeek();
        final LocalDate lastDateOfWeek = timeEntryWeek.lastDateOfWeek();

        final MonthFormat firstMonthFormat =
            firstDateOfWeek.getMonthValue() == lastDateOfWeek.getMonthValue() ? MonthFormat.NONE : MonthFormat.STRING;

        final YearFormat firstYearFormat =
            firstDateOfWeek.getYear() == lastDateOfWeek.getYear() ? YearFormat.NONE : YearFormat.FULL;

        final MonthFormat lastMonthFormat = MonthFormat.STRING;
        final YearFormat lastYearFormat = YearFormat.FULL;

        final String firstDateString = dateFormatter.formatDate(firstDateOfWeek, firstMonthFormat, firstYearFormat);
        final String lastDateString = dateFormatter.formatDate(lastDateOfWeek, lastMonthFormat, lastYearFormat);

        final List<TimeEntryDayDto> daysDto = timeEntryWeek.days()
            .stream()
            .filter(timeEntryDay -> !timeEntryDay.timeEntries().isEmpty() || !timeEntryDay.absences().isEmpty())
            .map(entry -> toTimeEntryDayDto(entry, locale, currentUser))
            .toList();

        final String weekHoursWorked = durationToTimeString(timeEntryWeek.workDuration().durationInMinutes());
        final String weekHoursWorkedShould = durationToTimeString(timeEntryWeek.shouldWorkingHours().durationInMinutes());
        final Duration weekOvertimeDuration = timeEntryWeek.overtime();
        final String weekOvertime = durationToTimeString(weekOvertimeDuration);
        final double weekRatio = timeEntryWeek.workedHoursRatio().multiply(BigDecimal.valueOf(100), new MathContext(2)).doubleValue();

        return TimeEntryWeekDto.builder()
            .calendarWeek(timeEntryWeek.calendarWeek())
            .from(firstDateString)
            .to(lastDateString)
            .hoursWorked(weekHoursWorked)
            .hoursWorkedShould(weekHoursWorkedShould)
            .hoursDelta(weekOvertime)
            .hoursDeltaNegative(weekOvertimeDuration.isNegative())
            .hoursWorkedRatio(weekRatio)
            .days(daysDto)
            .build();
    }

    private static String durationToTimeString(Duration duration) {
        // negative duration is only the case for overtime.
        // negative overtime is handled in the template.
        // -> just use positive values to format duration string
        return String.format("%02d:%02d", Math.abs(duration.toHours()), Math.abs(duration.toMinutesPart()));
    }

    private TimeEntryDayDto toTimeEntryDayDto(TimeEntryDay timeEntryDay, Locale locale, CurrentOidcUser currentUser) {

        final String dateString = dateFormatter.formatDate(timeEntryDay.date(), MonthFormat.STRING, YearFormat.FULL);
        final String workedHours = durationToTimeString(timeEntryDay.workDuration().durationInMinutes());
        final String workedHoursShould = durationToTimeString(timeEntryDay.shouldWorkingHours().durationInMinutes());
        final Duration hoursDelta = timeEntryDay.overtime();
        final double ratio = timeEntryDay.workedHoursRatio().multiply(BigDecimal.valueOf(100), new MathContext(2)).doubleValue();
        final List<TimeEntryDTO> dayTimeEntryDtos = timeEntryDay.timeEntries().stream().map(viewHelper::toTimeEntryDto).toList();
        final List<AbsenceEntryDto> absenceEntryDtos = timeEntryDay.absences().stream()
            .map(absence -> new AbsenceEntryDto(timeEntryDay.date(), absence.label(locale), absence.color()))
            .toList();

        final boolean allowedToBypass = timeEntryLockService.isUserAllowedToBypassLock(currentUser.getRoles());
        final boolean isAllowedToEdit = allowedToBypass || !timeEntryDay.locked();

        final String breakDeduction = timeEntryDay.breakDeduction().isZero()
            ? null
            : String.valueOf(timeEntryDay.breakDeduction().toMinutes());
        final String breakViolationMessageKey = BreakViolationHint.messageKey(timeEntryDay.breakViolations()).orElse(null);

        return TimeEntryDayDto.builder()
            .isLocked(timeEntryDay.locked())
            .isAllowedToEdit(isAllowedToEdit)
            .date(dateString)
            .dayOfWeek(timeEntryDay.date().getDayOfWeek())
            .hoursWorked(workedHours)
            .hoursWorkedShould(workedHoursShould)
            .hoursDelta(durationToTimeString(hoursDelta))
            .hoursDeltaNegative(hoursDelta.isNegative())
            .hoursWorkedRatio(ratio)
            .timeEntries(dayTimeEntryDtos)
            .absenceEntries(absenceEntryDtos)
            .breakDeduction(breakDeduction)
            .breakViolationMessageKey(breakViolationMessageKey)
            .build();
    }

    private static ViewedUserDto toViewedUserDto(User user) {
        return new ViewedUserDto(user.userLocalId().value(), user.givenName(), user.familyName(),
            user.fullName(), user.initials(), user.email().value());
    }

    private int lastWeekOfYear(int year) {
        // a mid-year date, so that its week-based year is the given year
        return (int) LocalDate.of(year, JUNE, 1).range(weekFields().weekOfWeekBasedYear()).getMaximum();
    }

    private YearAndWeek weekOf(LocalDate date) {
        final WeekFields weekFields = weekFields();
        return new YearAndWeek(date.get(weekFields.weekBasedYear()), date.get(weekFields.weekOfWeekBasedYear()));
    }

    // same week rules as UserDateService#firstDayOfWeek(Year, int), which getEntryWeekPage uses to resolve year and week
    private WeekFields weekFields() {
        return WeekFields.of(userSettingsProvider.firstDayOfWeek(), WeekFields.of(GERMANY).getMinimalDaysInFirstWeek());
    }
}
