package com.luaspets.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.luaspets.exception.BusinessException;

/**
 * Guarda en disco las fotos que suben los usuarios (mascotas, productos) y
 * devuelve la ruta pública {@code /uploads/<carpeta>/<uuid>.<ext>}.
 *
 * El tipo se detecta por la firma de bytes del archivo (JPEG, PNG o WebP),
 * nunca por la extensión ni por el Content-Type que envía el navegador, y el
 * nombre en disco es siempre un UUID: el nombre original no se usa.
 */
@Service
public class ImagenStorageService {

    public static final String PREFIJO_PUBLICO = "/uploads/";
    public static final long TAMANO_MAXIMO = 5L * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(ImagenStorageService.class);

    private final Path raiz;

    public ImagenStorageService(@Value("${luaspets.uploads.dir:uploads}") String directorio) {
        this.raiz = Path.of(directorio).toAbsolutePath().normalize();
        try {
            // Debe existir al arrancar para que el resource handler lo sirva como directorio.
            Files.createDirectories(raiz);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear el directorio de uploads " + raiz, e);
        }
    }

    public Path getRaiz() {
        return raiz;
    }

    /** @return ruta pública de la imagen, o {@code null} si no se envió archivo. */
    public String guardar(MultipartFile archivo, String carpeta) {
        if (archivo == null || archivo.isEmpty()) {
            return null;
        }
        if (archivo.getSize() > TAMANO_MAXIMO) {
            throw new BusinessException("La imagen supera los 5 MB. Elige una foto más liviana.");
        }
        String extension;
        try (InputStream in = archivo.getInputStream()) {
            extension = detectarExtension(in.readNBytes(12));
        } catch (IOException e) {
            throw new BusinessException("No pudimos leer la imagen. Intenta con otra foto.");
        }
        if (extension == null) {
            throw new BusinessException("El archivo no es una imagen válida. Usa una foto JPG, PNG o WebP.");
        }
        String nombre = UUID.randomUUID() + "." + extension;
        try {
            Path destinoDir = raiz.resolve(carpeta).normalize();
            if (!destinoDir.startsWith(raiz)) {
                throw new IllegalArgumentException("Carpeta inválida");
            }
            Files.createDirectories(destinoDir);
            try (InputStream in = archivo.getInputStream()) {
                Files.copy(in, destinoDir.resolve(nombre), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("No se pudo guardar la imagen subida", e);
            throw new BusinessException("No pudimos guardar la imagen. Intenta nuevamente.");
        }
        return PREFIJO_PUBLICO + carpeta + "/" + nombre;
    }

    /** Borra una imagen subida previamente; ignora rutas que no sean de /uploads/. */
    public void eliminar(String rutaPublica) {
        if (rutaPublica == null || !rutaPublica.startsWith(PREFIJO_PUBLICO)) {
            return;
        }
        Path archivo = raiz.resolve(rutaPublica.substring(PREFIJO_PUBLICO.length())).normalize();
        if (!archivo.startsWith(raiz)) {
            return;
        }
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException e) {
            log.warn("No se pudo borrar la imagen {}", rutaPublica, e);
        }
    }

    static String detectarExtension(byte[] cabecera) {
        if (cabecera.length >= 3 && (cabecera[0] & 0xFF) == 0xFF && (cabecera[1] & 0xFF) == 0xD8
                && (cabecera[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        byte[] png = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
        if (cabecera.length >= 8 && Arrays.equals(Arrays.copyOf(cabecera, 8), png)) {
            return "png";
        }
        if (cabecera.length >= 12 && cabecera[0] == 'R' && cabecera[1] == 'I' && cabecera[2] == 'F'
                && cabecera[3] == 'F' && cabecera[8] == 'W' && cabecera[9] == 'E' && cabecera[10] == 'B'
                && cabecera[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
