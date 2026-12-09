package de.focusshift.zeiterfassung.integration.user;

import java.time.Instant;
import java.util.UUID;

/**
 * Published on rabbitmq after zeiterfassung created a user, e.g. on its first login. Other applications may answer
 * with the data zeiterfassung could not take for this user before, like its absences.
 *
 * @param id        event identifier
 * @param tenantId  tenant identifier
 * @param username  user identifier, the {@code sub} of the user
 * @param createdAt when the user was created
 */
record UserCreatedRabbitEvent(
    UUID id,
    String tenantId,
    String username,
    Instant createdAt
) {
}
