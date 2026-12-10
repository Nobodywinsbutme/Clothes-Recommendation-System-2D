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
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaMigrationTest extends IntegrationTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("An empty database gets the account and Studio schemas")
    void emptyDatabaseIsMigratedToVersion2() {
        List<String> tables = jdbc.queryForList(
            "select table_name from information_schema.tables where table_schema = database()",
            String.class);
        assertThat(tables).contains("users", "outfit_history", "studio_looks", "studio_loves",
                "studio_replacements", "studio_impressions");

        assertThat(jdbc.queryForList(
                "select version from flyway_schema_history where success = 1 order by installed_rank",
                String.class)).containsExactlyElementsOf(migrationVersions());
    }

    // Đọc version từ chính thư mục migration, nên thêm V5, V6... không phải sửa (mở khóa) test này nữa.
    static List<String> migrationVersions() {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/V*__*.sql");
            List<String> versions = Arrays.stream(files)
                    .map(f -> f.getFilename().substring(1, f.getFilename().indexOf("__")))
                    .sorted(Comparator.comparingInt(Integer::parseInt))
                    .toList();
            assertThat(versions).as("migration files on the classpath").startsWith("1", "2");
            return versions;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

    @Test
    void legacyStudioKeepsItsRowsAndReceivesMissingTablesAfterExplicitBaseline() {
        String db = "legacy_studio";
        rootJdbc(MYSQL.getJdbcUrl()).execute("create database " + db);
        String url = MYSQL.getJdbcUrl().replace("/" + MYSQL.getDatabaseName(), "/" + db);
        var source = new DriverManagerDataSource(url, "root", MYSQL.getPassword());
        var old = new JdbcTemplate(source);
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V1__init_schema.sql"),
                new ClassPathResource("db/migration/V2__studio_tables.sql")).execute(source);
        old.execute("drop table studio_impressions, studio_replacements");
        old.update("insert into users(id,email,password_hash,display_name,created_at) values(1,'test@example.invalid','test','Test',now())");
        old.update("insert into outfit_history(user_id,title,item_ids,created_at) values(1,'Old look','12',now())");
        old.update("insert into studio_looks(id,owner_id,title,items,answers,feedback,pair_key) values('look',1,'Saved','[]','{}','{}','12')");
        old.update("insert into studio_loves(user_id,look_key) values(1,'look')");

        assertThatThrownBy(() -> startApp(url, "root", MYSQL.getPassword()).close())
                .hasStackTraceContaining("non-empty schema");
        try (var upgraded = startApp(url, "root", MYSQL.getPassword(), "--spring.flyway.baseline-on-migrate=true")) {
            assertThat(upgraded.isActive()).isTrue();
            assertThat(old.queryForList("select type from flyway_schema_history order by installed_rank", String.class))
                    .containsExactlyElementsOf(baselineThenSql());
            assertThat(old.queryForObject("select count(*) from studio_impressions", Integer.class)).isZero();
            assertThat(old.queryForObject("select count(*) from studio_replacements", Integer.class)).isZero();
            assertThat(old.queryForObject("select count(*) from studio_loves l join studio_looks s on l.look_key=s.id join users u on u.id=s.owner_id join outfit_history h on h.user_id=u.id where h.title='Old look' and s.title='Saved'", Integer.class)).isOne();
        }
    }

    // V1 thành mốc baseline, mọi version sau đó chạy như một migration SQL
    private static List<String> baselineThenSql() {
        List<String> types = new ArrayList<>(List.of("BASELINE"));
        types.addAll(Collections.nCopies(migrationVersions().size() - 1, "SQL"));
        return types;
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
