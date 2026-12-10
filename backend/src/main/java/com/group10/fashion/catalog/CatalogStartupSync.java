package com.group10.fashion.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

// Mỗi lần backend khởi động: file seed đổi thì nạp lại, không đổi thì bỏ qua.
// File thiếu hoặc lỗi chỉ ghi log và giữ catalog cũ; đăng nhập và các API khác vẫn chạy bình thường.
@Component
public class CatalogStartupSync implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogStartupSync.class);

    private final CatalogLoader loader;
    private final Path seedFile;

    public CatalogStartupSync(CatalogLoader loader, @Value("${app.catalog.seed-file}") String seedFile) {
        this.loader = loader;
        this.seedFile = Path.of(seedFile).toAbsolutePath().normalize();
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!Files.isRegularFile(seedFile)) {
            log.warn("catalog seed file not found: {} - keeping the current catalog", seedFile);
            return;
        }
        try {
            long start = System.nanoTime();
            CatalogLoader.Result result = loader.loadIfChanged(seedFile);
            if (result.loaded()) {
                log.info("catalog loaded: {} items from {} in {} ms",
                    result.itemCount(), seedFile, (System.nanoTime() - start) / 1_000_000);
            } else {
                log.info("catalog up to date ({} items, {})", result.itemCount(), seedFile);
            }
        } catch (CatalogFileException e) {
            log.error("catalog not loaded, keeping the current one: {}", e.getMessage());
        } catch (DataAccessException e) {
            log.error("catalog not loaded, keeping the current one: database error", e);
        }
    }
}
