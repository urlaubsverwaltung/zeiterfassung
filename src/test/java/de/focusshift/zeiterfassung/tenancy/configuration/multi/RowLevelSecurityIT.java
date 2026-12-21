package de.focusshift.zeiterfassung.tenancy.configuration.multi;

import de.focusshift.zeiterfassung.MultiTenantPostgreSQLContainer;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that every table is isolated per tenant with row level security, and the policies that do not use a plain tenant_id column.
 */
class RowLevelSecurityIT {

    private static final MultiTenantPostgreSQLContainer postgres = new MultiTenantPostgreSQLContainer();

    private static final List<String> TABLES_WITHOUT_TENANT_DATA = List.of("databasechangelog", "databasechangeloglock", "shedlock");
    private static final List<String> ADMIN_TABLES = List.of("oidc_client", "tenant");

    private static DriverManagerDataSource admin;

    @BeforeAll
    static void migrateAndInsertTwoTenants() throws Exception {
        postgres.start();

        admin = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());

        final SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(admin);
        liquibase.setChangeLog("classpath:/db/changelog/db.changelog-main.xml");
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();

        // the admin user owns the tables and is not restricted by row level security
        final JdbcTemplate jdbc = new JdbcTemplate(admin);
        for (long id : new long[]{1, 2}) {
            final String tenantId = "tenant-" + id;
            jdbc.update("INSERT INTO tenant (id, tenant_id, status, created_at) VALUES (?, ?, 'ACTIVE', now())", id, tenantId);
            jdbc.update("INSERT INTO oidc_client (id, tenant_id, client_secret) VALUES (?, ?, 'secret')", id, tenantId);
            jdbc.update("INSERT INTO tenant_user (id, tenant_id, uuid, given_name, family_name, email, created_at) VALUES (?, ?, ?, 'Bruce', 'Wayne', 'batman@example.org', now())", id, tenantId, "user-" + id);
            jdbc.update("INSERT INTO tenant_user_authorities (tenant_user_id, authorities) VALUES (?, 'ZEITERFASSUNG_USER')", id);
            jdbc.update("INSERT INTO revinfo (id, timestamp, tenant_id, updated_by) VALUES (?, 0, ?, ?)", id, tenantId, "user-" + id);
            // like envers writes it: without tenant_id
            jdbc.update("INSERT INTO time_entry_aud (id, rev, revtype, owner, comment) VALUES (?, ?, 0, ?, 'hard work')", id, id, "user-" + id);
        }
    }

    @Test
    void ensureEveryTableWithTenantDataHasRowLevelSecurity() {
        final JdbcTemplate jdbc = new JdbcTemplate(admin);

        final List<String> tablesWithoutRowLevelSecurity = jdbc.queryForList(
            "SELECT relname FROM pg_class WHERE relnamespace = current_schema()::regnamespace AND relkind IN ('r', 'p') AND NOT relrowsecurity ORDER BY relname",
            String.class);
        assertThat(tablesWithoutRowLevelSecurity)
            .as("a new table with data of a tenant needs row level security and a tenant isolation policy")
            .containsExactlyElementsOf(TABLES_WITHOUT_TENANT_DATA);

        // row level security without a policy hides every row from the application user
        final List<String> tablesWithoutPolicy = jdbc.queryForList(
            "SELECT relname FROM pg_class c WHERE relnamespace = current_schema()::regnamespace AND relrowsecurity AND NOT EXISTS (SELECT 1 FROM pg_policy WHERE polrelid = c.oid) ORDER BY relname",
            String.class);
        assertThat(tablesWithoutPolicy)
            .as("only the admin tables are hidden from the application user")
            .containsExactlyElementsOf(ADMIN_TABLES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"oidc_client", "tenant"})
    void ensureAdminTableIsHiddenFromApplicationUser(String table) throws SQLException {
        assertThat(new JdbcTemplate(admin).queryForObject("SELECT count(*) FROM " + table, Long.class)).isEqualTo(2);
        assertThat(asTenant("tenant-1").queryForObject("SELECT count(*) FROM " + table, Long.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"revinfo", "time_entry_aud", "tenant_user_authorities"})
    void ensureTenantSeesOnlyItsOwnRows(String table) throws SQLException {
        assertThat(asTenant("tenant-1").queryForObject("SELECT count(*) FROM " + table, Long.class)).isOne();
        assertThat(asTenant("tenant-2").queryForObject("SELECT count(*) FROM " + table, Long.class)).isOne();
        assertThat(asTenant("unknown").queryForObject("SELECT count(*) FROM " + table, Long.class)).isZero();
    }

    @Test
    void ensureTenantCannotWriteRowsOfAnotherTenant() throws SQLException {
        final JdbcTemplate tenant1 = asTenant("tenant-1");

        assertThatThrownBy(() -> tenant1.update("INSERT INTO tenant_user_authorities (tenant_user_id, authorities) VALUES (2, 'ZEITERFASSUNG_PERMISSIONS_EDIT_ALL')"))
            .hasMessageContaining("row-level security");
        assertThatThrownBy(() -> tenant1.update("INSERT INTO revinfo (id, timestamp, tenant_id) VALUES (3, 0, 'tenant-2')"))
            .hasMessageContaining("row-level security");
        assertThatThrownBy(() -> tenant1.update("INSERT INTO time_entry_aud (id, rev, revtype) VALUES (3, 2, 0)"))
            .hasMessageContaining("row-level security");
    }

    @Test
    void ensureTenantCanWriteItsOwnRows() throws SQLException {
        final JdbcTemplate tenant1 = asTenant("tenant-1");

        // envers writes the revision first and the history row in the same transaction
        tenant1.update("INSERT INTO revinfo (id, timestamp, tenant_id) VALUES (10, 0, 'tenant-1')");
        tenant1.update("INSERT INTO time_entry_aud (id, rev, revtype) VALUES (10, 10, 0)");
        tenant1.update("INSERT INTO tenant_user_authorities (tenant_user_id, authorities) VALUES (1, 'ZEITERFASSUNG_VIEW_REPORT_ALL')");

        assertThat(tenant1.queryForObject("SELECT count(*) FROM time_entry_aud WHERE rev = 10", Long.class)).isOne();
        assertThat(asTenant("tenant-2").queryForObject("SELECT count(*) FROM time_entry_aud WHERE rev = 10", Long.class)).isZero();
    }

    /**
     * The app user on one connection with the tenant set, like {@link TenantAwareDataSource} does.
     */
    private static JdbcTemplate asTenant(String tenantId) throws SQLException {
        final SingleConnectionDataSource dataSource = new SingleConnectionDataSource(postgres.getJdbcUrl(), "app_user", "app_password", true);
        final JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, false)", String.class, tenantId);
        return jdbc;
    }
}
