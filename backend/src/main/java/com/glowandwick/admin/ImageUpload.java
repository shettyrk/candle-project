package com.glowandwick.admin;

import static org.springframework.http.HttpStatus.*;

import io.minio.*;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ImageUpload {
    @Value("${S3_ENDPOINT:https://s3.ap-south-1.amazonaws.com}")
    String endpoint;

    @Value("${S3_ACCESS_KEY:}")
    String access;

    @Value("${S3_SECRET_KEY:}")
    String secret;

    @Value("${S3_BUCKET:}")
    String bucket;

    @Value("${IMAGE_BASE_URL:}")
    String base;

    @PostMapping("/api/v1/admin/images")
    Object upload(@RequestParam MultipartFile file) throws Exception {
        if (access.isBlank()
                || secret.isBlank()
                || bucket.isBlank()
                || (!base.startsWith("https://") && !base.equals("/images")))
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Image storage requires configuration");
        byte[] bytes;
        try (var stream = ImageIO.createImageInputStream(file.getInputStream());
                var out = new ByteArrayOutputStream()) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new ResponseStatusException(BAD_REQUEST, "Upload a JPEG or PNG");
            var reader = readers.next();
            try {
                reader.setInput(stream);
                if (!Set.of("jpeg", "png").contains(reader.getFormatName().toLowerCase(Locale.ROOT))
                        || (long) reader.getWidth(0) * reader.getHeight(0) > 12_000_000)
                    throw new ResponseStatusException(BAD_REQUEST, "Upload a JPEG or PNG under 12 megapixels");
                ImageIO.write(reader.read(0), "png", out);
                bytes = out.toByteArray();
            } finally {
                reader.dispose();
            }
        }
        UUID id = UUID.randomUUID();
        String key = "products/" + id + ".png";
        client().putObject(PutObjectArgs.builder().bucket(bucket).object(key).stream(
                        new ByteArrayInputStream(bytes), (long) bytes.length, null)
                .contentType("image/png")
                .build());
        return Map.of(
                "url",
                base.equals("/images") ? "/images/upload-" + id + ".png" : base.replaceAll("/$", "") + "/" + key);
    }

    private volatile MinioClient storage;

    /** Shared so image requests reuse one HTTP connection pool instead of opening a new one each time. */
    private MinioClient client() {
        var current = storage;
        if (current == null) {
            synchronized (this) {
                current = storage;
                if (current == null)
                    storage = current = MinioClient.builder()
                            .endpoint(endpoint)
                            .credentials(access, secret)
                            .build();
            }
        }
        return current;
    }

    @GetMapping(value = "/api/v1/media/{id}.png", produces = "image/png")
    ResponseEntity<InputStreamResource> image(@PathVariable UUID id) throws Exception {
        if (!base.equals("/images") || bucket.isBlank()) throw new ResponseStatusException(NOT_FOUND);
        try {
            var stream = client().getObject(GetObjectArgs.builder()
                    .bucket(bucket)
                    .object("products/" + id + ".png")
                    .build());
            return ResponseEntity.ok()
                    .cacheControl(
                            CacheControl.maxAge(java.time.Duration.ofDays(30)).cachePublic())
                    .contentType(MediaType.IMAGE_PNG)
                    .body(new InputStreamResource(stream));
        } catch (io.minio.errors.ErrorResponseException e) {
            if ("NoSuchKey".equals(e.errorResponse().code())) throw new ResponseStatusException(NOT_FOUND);
            throw new ResponseStatusException(BAD_GATEWAY, "Image storage unavailable");
        }
    }
}
