package com.test.sellyourhousehold;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
public class UploadService {
    private static final long MAX_BYTES = 5 * 1024 * 1024;
    private static final long MAX_PIXELS = 20_000_000;
    private final Path uploadDirectory;

    public UploadService(@Value("${marketplace.upload-dir:./uploads}") String uploadDirectory) {
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    public String store(MultipartFile image) {
        if (image == null || image.isEmpty() || image.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("Choose a product photo smaller than 5 MB.");
        }
        try {
            byte[] bytes = image.getBytes();
            String extension;
            try {
                extension = validateImage(bytes);
            } catch (IOException exception) {
                throw new IllegalArgumentException("Upload a valid PNG, JPEG, or GIF image.", exception);
            }
            Files.createDirectories(uploadDirectory);
            String filename = UUID.randomUUID() + "." + extension;
            Files.write(uploadDirectory.resolve(filename), bytes);
            return "/api/uploads/" + filename;
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The photo could not be saved.", exception);
        }
    }

    public Path locate(String filename) {
        if (filename == null || !filename.matches("[a-f0-9-]{36}\\.(png|jpe?g|gif)")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Path file = uploadDirectory.resolve(filename).normalize();
        if (!file.getParent().equals(uploadDirectory) || !Files.isRegularFile(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return file;
    }

    private String validateImage(byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("Upload a valid PNG, JPEG, or GIF image.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    throw new IllegalArgumentException("Image dimensions must be 20 megapixels or smaller.");
                }
                reader.read(0);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                return switch (format) {
                    case "png" -> "png";
                    case "jpeg", "jpg" -> "jpg";
                    case "gif" -> "gif";
                    default -> throw new IllegalArgumentException("Upload a PNG, JPEG, or GIF image.");
                };
            } finally {
                reader.dispose();
            }
        }
    }
}
