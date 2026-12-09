package de.focusshift.zeiterfassung.integration.user;

import de.focusshift.zeiterfassung.tenancy.tenant.TenantContextHolder;
import de.focusshift.zeiterfassung.tenancy.tenant.TenantId;
import de.focusshift.zeiterfassung.tenancy.user.TenantUser;
import de.focusshift.zeiterfassung.tenancy.user.TenantUserCreatedEvent;
import org.slf4j.Logger;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

class UserRabbitEventPublisher {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final RabbitTemplate rabbitTemplate;
    private final TenantContextHolder tenantContextHolder;
    private final UserRabbitmqConfigurationProperties properties;

    UserRabbitEventPublisher(RabbitTemplate rabbitTemplate, TenantContextHolder tenantContextHolder, UserRabbitmqConfigurationProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.tenantContextHolder = tenantContextHolder;
        this.properties = properties;
    }

    /**
     * After the commit only: an answer to the event must find the user.
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void publishUserCreated(TenantUserCreatedEvent event) {
        final TenantUser tenantUser = event.tenantUser();
        tenantContextHolder.getCurrentTenantId().ifPresentOrElse(
            tenantId -> publish(tenantUser, tenantId),
            () -> LOG.error("Cannot publish user created event for user={} without tenantId.", tenantUser.id())
        );
    }

    private void publish(TenantUser tenantUser, TenantId tenantId) {
        final UserCreatedRabbitEvent userCreatedRabbitEvent = new UserCreatedRabbitEvent(UUID.randomUUID(), tenantId.tenantId(), tenantUser.id(), tenantUser.createdAt());
        final String topic = properties.getTopic();
        final String routingKey = properties.getRoutingKeyCreated().formatted(tenantId.tenantId());

        LOG.info("publish rabbit UserCreatedEvent id={} tenantId={} user={} to topic={}", userCreatedRabbitEvent.id(), tenantId.tenantId(), tenantUser.id(), topic);
        rabbitTemplate.convertAndSend(topic, routingKey, userCreatedRabbitEvent);
    }
}
