package com.campus.animal;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class DatabaseMigrationTests {

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("campus_animal_test");

    @Test
    void migratesAnEmptyMysqlDatabase() throws Exception {
        var flyway = Flyway.configure()
                .dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .locations("classpath:db/migration")
                .load();

        flyway.migrate();
        flyway.validate();

        try (var connection = DriverManager.getConnection(
                mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
                var statement = connection.createStatement();
                var tables = statement.executeQuery("""
                        SELECT COUNT(*) FROM information_schema.tables
                        WHERE table_schema = DATABASE()
                          AND table_name IN ('users', 'roles', 'user_roles',
                                             'volunteer_applications', 'audit_logs',
                                             'idempotency_records', 'notification_outbox',
                                             'media_files')
                        """)) {
            tables.next();
            assertEquals(8, tables.getInt(1));
        }
    }

    @Test void upgradesV1502AndMigratesEmptyDatabaseIdempotently() throws Exception {
        String url=System.getenv().getOrDefault("CAMPUS_MIGRATION_DB_URL","jdbc:tc:mysql:8.4:///campus_migration");
        String user=System.getenv().getOrDefault("CAMPUS_TEST_DB_USER","test");
        String password=System.getenv().getOrDefault("CAMPUS_TEST_DB_PASSWORD","test");
        // Holding the connection keeps a Testcontainers JDBC database alive across Flyway instances.
        try (var connection=DriverManager.getConnection(url,user,password)) {
            var baseline=Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration").target("1502").load();
            assertThat(baseline.info().current()).as("Use an empty, dedicated migration-test database").isNull();
            baseline.migrate();
            try(var statement=connection.createStatement()) {
                statement.executeUpdate("INSERT INTO users(id,username,password_hash,nickname,status) VALUES(99001,'migration-user','test-only','migration','ACTIVE')");
            }
            var latest=Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration").load();
            // V1503 animal tables, V1504 clue decisions, V1505 media metadata, V1506 media bindings.
            assertThat(latest.migrate().migrationsExecuted).isEqualTo(6); // Also V1507 posts and V1508 community attachments/follows.
            latest.validate();
            assertThat(latest.migrate().migrationsExecuted).isZero();
            try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT COUNT(*) FROM users WHERE id=99001")) {
                rows.next();assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var statement=connection.createStatement();var rows=statement.executeQuery("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                AND table_name IN ('activity_areas','animals','animal_clues','animal_clue_decisions','media_bindings')
                """)) {
                rows.next();assertThat(rows.getInt(1)).isEqualTo(5);
            }
            try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT COUNT(*) FROM activity_areas")) {
                rows.next();assertThat(rows.getInt(1)).isZero();
            }
        }
    }
}

