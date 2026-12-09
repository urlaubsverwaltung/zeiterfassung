package de.focusshift.zeiterfassung.integration.user;

import de.focusshift.zeiterfassung.tenancy.tenant.TenantContextHolder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(value = "zeiterfassung.integration.user.enabled", havingValue = "true")
@EnableConfigurationProperties(UserRabbitmqConfigurationProperties.class)
class UserRabbitmqConfiguration {

    @Bean
    UserRabbitEventPublisher userRabbitEventPublisher(
        RabbitTemplate rabbitTemplate,
        TenantContextHolder tenantContextHolder,
        UserRabbitmqConfigurationProperties properties
    ) {
        return new UserRabbitEventPublisher(rabbitTemplate, tenantContextHolder, properties);
    }

    @Configuration
    @ConditionalOnProperty(value = "zeiterfassung.integration.user.manage-topology", havingValue = "true")
    static class ManageTopologyConfiguration {

        private final UserRabbitmqConfigurationProperties properties;

        ManageTopologyConfiguration(UserRabbitmqConfigurationProperties properties) {
            this.properties = properties;
        }

        @Bean
        TopicExchange userTopic() {
            return new TopicExchange(properties.getTopic());
        }
    }
}
