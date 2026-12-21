package de.focusshift.zeiterfassung.workingtime;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class WorkingTimeNotFoundException extends RuntimeException {

    public WorkingTimeNotFoundException(WorkingTimeId workingTimeId) {
        super("could not find WorkingTime=%s".formatted(workingTimeId));
    }
}
