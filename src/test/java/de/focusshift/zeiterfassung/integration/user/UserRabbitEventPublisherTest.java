package de.focusshift.zeiterfassung.integration.user;

import de.focusshift.zeiterfassung.tenancy.tenant.TenantContextHolder;
import de.focusshift.zeiterfassung.tenancy.tenant.TenantId;
import de.focusshift.zeiterfassung.tenancy.user.EMailAddress;
import de.focusshift.zeiterfassung.tenancy.user.TenantUser;
import de.focusshift.zeiterfassung.tenancy.user.TenantUserCreatedEvent;
import de.focusshift.zeiterfassung.tenancy.user.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserRabbitEventPublisherTest {

    private UserRabbitEventPublisher sut;

    @Mock
    private RabbitTemplate rabbitTemplate;
    @Mock
    private TenantContextHolder tenantContextHolder;

    @BeforeEach
    void setUp() {
        sut = new UserRabbitEventPublisher(rabbitTemplate, tenantContextHolder, new UserRabbitmqConfigurationProperties());
    }

    @Test
    void publishesCreatedUserOfTheTenant() {
        when(tenantContextHolder.getCurrentTenantId()).thenReturn(Optional.of(new TenantId("tenant")));

        final Instant createdAt = Instant.parse("2027-01-28T08:00:00Z");
        sut.publishUserCreated(new TenantUserCreatedEvent(tenantUser("4f8e2c1a", createdAt)));

        final ArgumentCaptor<UserCreatedRabbitEvent> captor = ArgumentCaptor.forClass(UserCreatedRabbitEvent.class);
        verify(rabbitTemplate).convertAndSend(eq("zeiterfassung.topic"), eq("ZE.EVENT.tenant.USER.CREATED"), captor.capture());
        assertThat(captor.getValue()).satisfies(event -> {
            assertThat(event.id()).isNotNull();
            assertThat(event.tenantId()).isEqualTo("tenant");
            assertThat(event.username()).isEqualTo("4f8e2c1a");
            assertThat(event.createdAt()).isEqualTo(createdAt);
        });
    }

    @Test
    void publishesNothingWithoutTenant() {
        when(tenantContextHolder.getCurrentTenantId()).thenReturn(Optional.empty());

        sut.publishUserCreated(new TenantUserCreatedEvent(tenantUser("4f8e2c1a", Instant.now())));

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    private static TenantUser tenantUser(String id, Instant createdAt) {
        return new TenantUser(id, 1L, "Bruce", "Wayne", new EMailAddress("bruce@example.org"), null, Set.of(), createdAt, createdAt, null, null, UserStatus.ACTIVE);
    }
}
