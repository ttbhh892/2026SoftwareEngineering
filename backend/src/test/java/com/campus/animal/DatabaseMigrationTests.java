package com.campus.animal;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class DatabaseMigrationTests {

    @Test void migratesAnEmptyMysqlDatabase() throws Exception {
        String url=System.getenv().getOrDefault("CAMPUS_EMPTY_DB_URL","jdbc:tc:mysql:8.4:///campus_empty");
        String user=System.getenv().getOrDefault("CAMPUS_TEST_DB_USER","test");
        String password=System.getenv().getOrDefault("CAMPUS_TEST_DB_PASSWORD","test");
        try(var connection=DriverManager.getConnection(url,user,password)) {
            var flyway=Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration").load();
            assertThat(flyway.info().current()).isNull(); flyway.migrate(); flyway.validate();
            try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT COUNT(*) FROM rescue_cases")) {
                rows.next(); assertThat(rows.getInt(1)).isZero();
            }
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
            // V1503 through V1511 includes rescue task and resource history.
            assertThat(latest.migrate().migrationsExecuted).isEqualTo(9);
            latest.validate();
            assertThat(latest.migrate().migrationsExecuted).isZero();
            try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT COUNT(*) FROM users WHERE id=99001")) {
                rows.next();assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var statement=connection.createStatement();var rows=statement.executeQuery("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                AND table_name IN ('activity_areas','animals','animal_clues','animal_clue_decisions','media_bindings',
                    'rescue_tasks','task_participants','rescue_task_history','rescue_resource_requests','rescue_resource_history')
                """)) {
                rows.next();assertThat(rows.getInt(1)).isEqualTo(10);
            }
            try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT COUNT(*) FROM activity_areas")) {
                rows.next();assertThat(rows.getInt(1)).isZero();
            }
        }
    }
}

