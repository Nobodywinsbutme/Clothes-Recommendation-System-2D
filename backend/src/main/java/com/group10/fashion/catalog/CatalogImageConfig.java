package com.group10.fashion.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

// Trả ảnh quần áo: /api/catalog/img/<thư mục>/<file>.jpg -> file trong thư mục ảnh.
// Spring tự chặn "..", không liệt kê thư mục, file không có thì trả 404.
@Configuration
public class CatalogImageConfig implements WebMvcConfigurer {

    private final String imageDir;

    public CatalogImageConfig(@Value("${app.catalog.image-dir}") String imageDir) {
        this.imageDir = imageDir;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Path.of(imageDir).toAbsolutePath().normalize().toUri().toString();
        // thiếu dấu "/" ở cuối thì Spring hiểu đây là một file, không phải thư mục
        if (!location.endsWith("/")) {
            location += "/";
        }
        registry.addResourceHandler("/api/catalog/img/**").addResourceLocations(location);
    }
}
