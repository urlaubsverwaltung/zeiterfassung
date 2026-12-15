package de.focusshift.zeiterfassung.tenancy.authentication;

import de.focusshift.zeiterfassung.tenancy.tenant.TenantId;
import org.slf4j.Logger;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

public class TenantIdProvider {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final List<TenantIdResolver> resolvers;

    public TenantIdProvider(List<TenantIdResolver> resolvers) {
        this.resolvers = resolvers;
    }

    public Optional<TenantId> resolve(OAuth2AuthenticationToken token) {
        return unambiguous(resolver -> resolver.resolve(token));
    }

    public Optional<TenantId> resolve(OAuth2LoginAuthenticationToken token) {
        return unambiguous(resolver -> resolver.resolve(token));
    }

    public Optional<TenantId> resolve(OidcUserAuthority authority) {
        return unambiguous(resolver -> resolver.resolve(authority));
    }

    private Optional<TenantId> unambiguous(Function<TenantIdResolver, Optional<TenantId>> fn) {
        final List<TenantId> tenantIds = resolvers.stream()
            .map(fn)
            .flatMap(Optional::stream)
            .distinct()
            .toList();

        // e.g. the realm of tenant A sends a tenant claim of tenant B: no resolver may overrule the other
        if (tenantIds.size() > 1) {
            LOG.warn("tenant id resolvers disagree {} - no tenant id resolved", tenantIds);
            return Optional.empty();
        }
        return tenantIds.stream().findFirst();
    }
}
