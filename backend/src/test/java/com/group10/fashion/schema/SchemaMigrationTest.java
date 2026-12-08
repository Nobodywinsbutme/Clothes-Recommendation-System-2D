package com.group10.fashion.schema;

import com.group10.fashion.FashionApplication;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaMigrationTest extends IntegrationTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("AC-1: empty database gets users, outfit_history and migration version 1")
    void ac1_emptyDatabaseIsMigratedToVersion1() {
        List<String> tables = jdbc.queryForList(
            "select table_name from information_schema.tables where table_schema = database()",
            String.class);
        assertThat(tables).contains("users", "outfit_history");

        Integer v1 = jdbc.queryForObject(
            "select count(*) from flyway_schema_history where version = '1' and success = 1",
            Integer.class);
        assertThat(v1).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-2: starting again on a migrated database runs no migration")
    void ac2_restartOnMigratedDatabaseRunsNothing() {
        Integer before = jdbc.queryForObject("select count(*) from flyway_schema_history", Integer.class);

        try (ConfigurableApplicationContext second = startApp(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())) {
            assertThat(second.isActive()).isTrue();
        }

        Integer after = jdbc.queryForObject("select count(*) from flyway_schema_history", Integer.class);
        assertThat(after).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-3: schema mismatch stops startup and the app does not create the missing table")
    void ac3_missingTableStopsStartupWithoutCreatingIt() {
        String db = "ac3_missing_table";
        JdbcTemplate root = rootJdbc(MYSQL.getJdbcUrl());
        root.execute("drop database if exists " + db);
        root.execute("create database " + db + " character set utf8mb4 collate utf8mb4_0900_ai_ci");
        root.execute("""
            create table %s.users (
              id bigint not null auto_increment primary key,
              email varchar(255) not null unique,
              password_hash varchar(255) not null,
              display_name varchar(255) not null,
              style_profile_json text,
              created_at datetime(6) not null
            ) engine=InnoDB""".formatted(db));

        String url = MYSQL.getJdbcUrl().replace("/" + MYSQL.getDatabaseName(), "/" + db);

        assertThatThrownBy(() -> startApp(url, "root", MYSQL.getPassword(), "--spring.flyway.enabled=false").close())
            .hasStackTraceContaining("outfit_history");

        Integer outfitTables = root.queryForObject(
            "select count(*) from information_schema.tables where table_schema = ? and table_name = 'outfit_history'",
            Integer.class, db);
        assertThat(outfitTables).isZero();
    }

    private ConfigurableApplicationContext startApp(String url, String user, String password, String... extraArgs) {
        String[] base = {
            "--spring.datasource.url=" + url,
            "--spring.datasource.username=" + user,
            "--spring.datasource.password=" + password,
            "--server.port=0"
        };
        String[] args = new String[base.length + extraArgs.length];
        System.arraycopy(base, 0, args, 0, base.length);
        System.arraycopy(extraArgs, 0, args, base.length, extraArgs.length);
        return new SpringApplicationBuilder(FashionApplication.class).run(args);
    }

    private JdbcTemplate rootJdbc(String url) {
        return new JdbcTemplate(new DriverManagerDataSource(url, "root", MYSQL.getPassword()));
    }
}
