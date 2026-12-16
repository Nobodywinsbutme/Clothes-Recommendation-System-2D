package com.group10.fashion.sync;

import com.group10.fashion.FashionApplication;
import com.group10.fashion.support.IntegrationTestBase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.RestClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MainSync2Test extends IntegrationTestBase {

    private static final String SEED = "../seed/all_outfits/items.jsonl";
    private static final String LOOK = "00000000-0000-0000-0000-000000000007";

    @Test
    @DisplayName("AC-2, AC-3, AC-4: a database filled by main's code gets unsigned ids and img/ photos")
    void ac2_ac3_ac4_databaseOfMainIsUpgraded() throws Exception {
        JdbcTemplate root = jdbcFor(MYSQL.getJdbcUrl());
        root.execute("drop database if exists sync_from_main");
        root.execute("create database sync_from_main character set utf8mb4 collate utf8mb4_0900_ai_ci");
        String url = MYSQL.getJdbcUrl().replace("/" + MYSQL.getDatabaseName(), "/sync_from_main");
        Flyway.configure().dataSource(url, "root", MYSQL.getPassword()).target("4").load().migrate();
        JdbcTemplate db = jdbcFor(url);

        // main lưu id lớn hơn 2^63−1 vào bigint nên DB thấy số âm
        db.update("""
            insert into catalog_items(id,image,category,category_type,attributes,color) values
              (-9070654482799046732,'all_outfits/items/top_031.png','top','upper','[]','pink'),
              (-1,'all_outfits/items/a.png','top','upper','[]','pink'),
              (-9223372036854775808,'all_outfits/items/b.png','top','upper','[]','pink'),
              (9223372036854775807,'all_outfits/items/c.png','top','upper','[]','pink'),
              (0,'img/z/img_0.jpg','Blouse','upper','[]','pink'),
              (13,'img/a/img_1.jpg','Blouse','upper','[]','pink'),
              (139798,'img/b/img_2.jpg','Jeans','lower','[]','blue')""");
        // file seed không đổi: backend sẽ bỏ qua bước nạp, nên chỉ migration sửa được ảnh
        db.update("insert into catalog_sync(id,source_sha256,item_count,loaded_at) values(1,?,7,now(6))", sha256(SEED));
        db.update("insert into users(id,email,password_hash,display_name,created_at) values(1,'main@example.invalid','x','Main',now())");
        db.update("insert into looks(id,owner_id,title,answers,feedback,created_at) values(?,1,'top + Jeans','{}','{}',now(6))", LOOK);
        db.update("insert into look_items(look_id,position,slot,item_id) values(?,0,'top',-9070654482799046732),(?,1,'bottom',139798)", LOOK, LOOK);

        try (ConfigurableApplicationContext app = new SpringApplicationBuilder(FashionApplication.class).run(
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=root",
                "--spring.datasource.password=" + MYSQL.getPassword(),
                "--server.port=0",
                "--app.catalog.seed-file=" + SEED)) {

            assertThat(db.queryForList("select version from flyway_schema_history where success = 1 order by installed_rank",
                String.class)).startsWith("1", "2", "3", "4", "5", "6");
            assertThat(db.queryForList("select concat(id, ' ', image) from catalog_items", String.class))
                .containsExactlyInAnyOrder(
                    "9376089590910504884 img/top_031.png",
                    "18446744073709551615 img/a.png",
                    "9223372036854775808 img/b.png",
                    "9223372036854775807 img/c.png",
                    "0 img/z/img_0.jpg",
                    "13 img/a/img_1.jpg",
                    "139798 img/b/img_2.jpg");
            assertThat(db.queryForList("select item_id from look_items where look_id = ? order by position", String.class, LOOK))
                .containsExactly("9376089590910504884", "139798");

            assertThatThrownBy(() -> db.update("delete from catalog_items where id = '9376089590910504884'"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("fk_look_items_item");
            assertThatThrownBy(() -> db.update(
                "insert into catalog_items(id,image,category,category_type,attributes,color) values('-5','img/x.png','top','upper','[]','red')"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("ck_catalog_items_id");

            Map<?, ?> item = RestClient.create("http://localhost:" + app.getEnvironment().getProperty("local.server.port"))
                .get().uri("/api/catalog/items/9376089590910504884").retrieve().body(Map.class);
            assertThat(item.get("id")).isEqualTo("9376089590910504884");
            assertThat(item.get("image")).isEqualTo("img/top_031.png");
        }
    }

    @Test
    @DisplayName("AC-6: AI_SUGGEST_TIMEOUT overrides the default wait")
    void ac6_envOverridesSuggestTimeout() throws Exception {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("fake-env", Map.of("AI_SUGGEST_TIMEOUT", "90s")));
        List<PropertySource<?>> main = new YamlPropertySourceLoader().load("main", new ClassPathResource("application.yml"));
        main.forEach(env.getPropertySources()::addLast);

        assertThat(env.getProperty("app.ai-service.suggest-timeout")).isEqualTo("90s");
    }

    private static JdbcTemplate jdbcFor(String url) {
        return new JdbcTemplate(new DriverManagerDataSource(url, "root", MYSQL.getPassword()));
    }

    private static String sha256(String file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(file))));
    }
}
