package com.luaspets.config;

import java.time.Duration;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.luaspets.service.ImagenStorageService;

/** Sirve las fotos subidas desde el directorio de uploads (nombres UUID inmutables). */
@Configuration
public class UploadsWebConfig implements WebMvcConfigurer {

    private final ImagenStorageService imagenStorageService;

    public UploadsWebConfig(ImagenStorageService imagenStorageService) {
        this.imagenStorageService = imagenStorageService;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(ImagenStorageService.PREFIJO_PUBLICO + "**")
                .addResourceLocations(imagenStorageService.getRaiz().toUri().toString())
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate());
    }
}
