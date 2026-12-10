package com.group10.fashion.sync;

import com.group10.fashion.FashionApplication;
import com.group10.fashion.support.IntegrationTestBase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class MainSyncTest extends IntegrationTestBase {

    // SHA-256 nội dung (bỏ \r) của các migration đã lên remote. File đã chạy ở đâu đó thì không được sửa.
    static final Map<String, String> PUSHED = Map.of(
        "V2__studio_tables.sql", "73d8afa83c3ea1a37798a104cc93211d2d7eb2ed9270b7f19b1affb6a2ed52af", // origin/main c807a7f
        "V3__catalog_items.sql", "609c65fc0808c2c854bd07415ff7173c2726d08e31874a59432c46ebd4598d73", // khoidev d15363c
        "V4__looks.sql", "dab77d51b74f98be6c1120c653afbae4eee89742a2f768bc7bcca41e60465af3");      // khoidev d15363c

    static final List<String> ALL_TABLES = List.of("users", "outfit_history", "studio_looks", "studio_loves",
        "studio_replacements", "studio_impressions", "catalog_items", "catalog_sync", "looks", "look_items");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Environment env;

    @Test
    @DisplayName("AC-2: versions 1-5 are exactly V1-V5, pushed files unchanged")
    void ac2_migrationFolderKeepsPushedFilesAndAddsV5() throws Exception {
        Map<Integer, Resource> byVersion = new TreeMap<>();
        for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/V*__*.sql")) {
            String name = r.getFilename();
            byVersion.put(Integer.parseInt(name.substring(1, name.indexOf("__"))), r);
        }
        List<String> upToFive = byVersion.entrySet().stream()
            .filter(e -> e.getKey() <= 5)
            .map(e -> e.getValue().getFilename())
            .toList();
        assertThat(upToFive).containsExactly("V1__init_schema.sql", "V2__studio_tables.sql",
            "V3__catalog_items.sql", "V4__looks.sql", "V5__item_ids_as_text.sql");

        for (Map.Entry<String, String> pushed : PUSHED.entrySet()) {
            Resource file = new ClassPathResource("db/migration/" + pushed.getKey());
            String text = new String(file.getContentAsByteArray(), StandardCharsets.UTF_8).replace("\r", "");
            String sha = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
            assertThat(sha).as(pushed.getKey()).isEqualTo(pushed.getValue());
        }
    }

    @Test
    @DisplayName("AC-3: a database migrated by main (V1+V2) reaches V5 and keeps its studio rows")
    void ac3_databaseFromMainIsUpgradedAndStudioRowsKept() {
        String url = newDatabase("sync_from_main");
        Flyway.configure().dataSource(url, "root", MYSQL.getPassword()).target("2").load().migrate();
        JdbcTemplate old = jdbcFor(url);
        old.update("insert into users(id,email,password_hash,display_name,created_at) values(1,'old@example.invalid','x','Old',now())");
        old.update("insert into studio_looks(id,owner_id,title,items,answers,feedback,pair_key) values('look-1',1,'Saved','[]','{}','{}','12-34')");
        old.update("insert into studio_loves(user_id,look_key) values(1,'look-1')");
        String before = studioRows(old);

        try (ConfigurableApplicationContext app = startApp(url)) {
            assertThat(app.isActive()).isTrue();
            assertThat(successfulVersions(old)).containsExactly("1", "2", "3", "4", "5");
            assertThat(studioRows(old)).isEqualTo(before);
            assertThat(tables(old)).contains("catalog_items", "looks", "look_items");
        }
    }

    @Test
    @DisplayName("AC-4: a fresh database reaches V5 with all ten tables")
    void ac4_freshDatabaseReachesV5() {
        assertThat(successfulVersions(jdbc)).startsWith("1", "2", "3", "4", "5");
        assertThat(tables(jdbc)).containsAll(ALL_TABLES);
    }

    @Test
    @DisplayName("AC-13: a database at d15363c (V4) gets V5, ids become text, looks keep their items")
    void ac13_databaseAtV4KeepsItemsAndLooks() {
        String url = newDatabase("sync_from_v4");
        Flyway.configure().dataSource(url, "root", MYSQL.getPassword()).target("4").load().migrate();
        JdbcTemplate old = jdbcFor(url);
        old.update("insert into users(id,email,password_hash,display_name,created_at) values(1,'v4@example.invalid','x','V4',now())");
        old.update("""
            insert into catalog_items(id,image,category,category_type,attributes,color) values
              (13,'img/a/img_1.jpg','Blouse','upper','[]','pink'),
              (139798,'img/b/img_2.jpg','Jeans','lower','[]','blue')""");
        String lookId = UUID.randomUUID().toString();
        old.update("insert into looks(id,owner_id,title,answers,feedback,created_at) values(?,1,'Blouse + Jeans','{}','{}',now(6))", lookId);
        old.update("insert into look_items(look_id,position,slot,item_id) values(?,0,'top',13),(?,1,'bottom',139798)", lookId, lookId);

        try (ConfigurableApplicationContext app = startApp(url)) {
            assertThat(successfulVersions(old)).containsExactly("1", "2", "3", "4", "5");
            assertThat(columnType(old, "catalog_items", "id")).isEqualTo("varchar");
            assertThat(columnType(old, "look_items", "item_id")).isEqualTo("varchar");
            assertThat(old.queryForList("select id from catalog_items order by id", String.class))
                .containsExactly("13", "139798");
            assertThat(old.queryForList("select item_id from look_items where look_id = ? order by position",
                String.class, lookId)).containsExactly("13", "139798");

            // khóa ngoại vẫn chặn xóa món đang nằm trong look
            assertThatThrownBy(() -> old.update("delete from catalog_items where id = '13'"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("fk_look_items_item");
            // check chỉ nhận dạng chuẩn: "013" không được thành bản sao thứ hai của 13
            assertThatThrownBy(() -> old.update(
                "insert into catalog_items(id,image,category,category_type,attributes,color) values('013','img/c.jpg','Blouse','upper','[]','red')"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_catalog_items_id");
        }
    }

    @Test
    @DisplayName("AC-5: GET login stays 401 (main's any-method rule not taken)")
    void ac5_getLoginIsStill401() throws Exception {
        MvcResult res = mvc.perform(get("/api/auth/login")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-11: love and impression answer 404 until 006")
    void ac11_loveAndImpressionAre404() throws Exception {
        String token = newUserToken();
        for (String action : List.of("love", "impression")) {
            String path = "/api/studio/" + UUID.randomUUID() + "/" + action;
            MvcResult res = mvc.perform(put(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn();

            assertThat(res.getResponse().getStatus()).as(path).isEqualTo(404);
            assertNoInternals(body(res));
        }
    }

    @Test
    @DisplayName("AC-10: application.yml defaults to all_outfits, env vars override it")
    void ac10_mainConfigDefaultsToAllOutfits() throws Exception {
        Environment defaults = mainConfigWith(Map.of());
        assertThat(defaults.getProperty("app.catalog.seed-file")).isEqualTo("../seed/all_outfits/items.jsonl");
        assertThat(defaults.getProperty("app.catalog.image-dir")).isEqualTo("../data/all_outfits/items");

        Environment deepFashion = mainConfigWith(Map.of(
            "CATALOG_SEED_FILE", "../seed/deepfashion/items.jsonl",
            "CATALOG_IMAGE_DIR", "../data/img"));
        assertThat(deepFashion.getProperty("app.catalog.seed-file")).isEqualTo("../seed/deepfashion/items.jsonl");
        assertThat(deepFashion.getProperty("app.catalog.image-dir")).isEqualTo("../data/img");
    }

    @Test
    @DisplayName("AC-12: the test configuration keeps DeepFashion as the fixture catalog")
    void ac12_testsUseDeepFashion() {
        assertThat(new ClassPathResource("config/application.yml").exists())
            .as("src/test/resources/config/application.yml").isTrue();
        assertThat(env.getProperty("app.catalog.seed-file")).isEqualTo("../seed/deepfashion/items.jsonl");
        assertThat(env.getProperty("app.catalog.image-dir")).isEqualTo("../data/img");
    }

    // helpers

    /** chỉ đọc application.yml chính, không lấy biến môi trường của máy đang chạy test */
    private static Environment mainConfigWith(Map<String, Object> envVars) throws Exception {
        StandardEnvironment e = new StandardEnvironment();
        e.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        e.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        e.getPropertySources().addFirst(new MapPropertySource("fake-env", envVars));
        for (PropertySource<?> yaml : new YamlPropertySourceLoader().load("main", new ClassPathResource("application.yml"))) {
            e.getPropertySources().addLast(yaml);
        }
        return e;
    }

    private String newDatabase(String name) {
        JdbcTemplate root = jdbcFor(MYSQL.getJdbcUrl());
        root.execute("drop database if exists " + name);
        root.execute("create database " + name + " character set utf8mb4 collate utf8mb4_0900_ai_ci");
        return MYSQL.getJdbcUrl().replace("/" + MYSQL.getDatabaseName(), "/" + name);
    }

    private static JdbcTemplate jdbcFor(String url) {
        return new JdbcTemplate(new DriverManagerDataSource(url, "root", MYSQL.getPassword()));
    }

    // file seed không tồn tại: app chỉ ghi cảnh báo, không nạp 20.000 món vào DB thử
    private static ConfigurableApplicationContext startApp(String url) {
        return new SpringApplicationBuilder(FashionApplication.class).run(
            "--spring.datasource.url=" + url,
            "--spring.datasource.username=root",
            "--spring.datasource.password=" + MYSQL.getPassword(),
            "--server.port=0",
            "--app.catalog.seed-file=does-not-exist.jsonl");
    }

    private static List<String> successfulVersions(JdbcTemplate db) {
        return db.queryForList(
            "select version from flyway_schema_history where success = 1 order by installed_rank", String.class);
    }

    private static List<String> tables(JdbcTemplate db) {
        return db.queryForList(
            "select table_name from information_schema.tables where table_schema = database()", String.class);
    }

    private static String columnType(JdbcTemplate db, String table, String column) {
        return db.queryForObject("""
            select data_type from information_schema.columns
            where table_schema = database() and table_name = ? and column_name = ?""",
            String.class, table, column);
    }

    private static String studioRows(JdbcTemplate db) {
        return db.queryForList("select * from studio_looks order by id").toString()
            + db.queryForList("select * from studio_loves order by user_id, look_key").toString();
    }
}
