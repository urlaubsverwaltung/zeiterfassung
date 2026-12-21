package de.focusshift.zeiterfassung.usermanagement;

import de.focusshift.zeiterfassung.user.UserId;
import de.focusshift.zeiterfassung.user.UserIdComposite;
import org.springframework.web.bind.annotation.ResponseStatus;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Thrown when a user could not be found, answered with 404 when it reaches the web layer.
 */
@ResponseStatus(NOT_FOUND)
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(UserIdComposite userIdComposite) {
        super("could not find user=%s".formatted(userIdComposite));
    }

    public UserNotFoundException(UserLocalId userLocalId) {
        super("could not find user=%s".formatted(userLocalId));
    }

    public UserNotFoundException(UserId userId) {
        super("could not find user=%s".formatted(userId));
    }
}
