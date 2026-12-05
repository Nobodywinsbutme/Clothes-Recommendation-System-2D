package com.group10.fashion.config;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CatalogImages implements WebMvcConfigurer {
    @Value("${CATALOG_IMAGE_DIR:../data/img}")
    private String imageDirectory;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String directory = Path.of(imageDirectory).toAbsolutePath().normalize().toUri().toString();
        registry.addResourceHandler("/api/catalog/img/**")
                .addResourceLocations(directory.endsWith("/") ? directory : directory + "/");
    }
}
