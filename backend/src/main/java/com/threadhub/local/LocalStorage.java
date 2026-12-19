package com.threadhub.local;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.threadhub.storage.OssStorageService;
import com.threadhub.storage.config.OssProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import java.util.UUID;

// Local development only. Use the same ownership check in StorageController as for OSS.
@Profile({"threadhub-local","threadhub-docker"})
@Primary
@RestController
public class LocalStorage extends OssStorageService {
    private final String base;
    private final Path root = Path.of("../.local/uploads").toAbsolutePath().normalize();
    private final Cache<String, String> tickets = Caffeine.newBuilder()
            .maximumSize(1024).expireAfterWrite(Duration.ofMinutes(10)).build();

    private final java.util.Optional<DockerOss> cloud;
    public LocalStorage(OssProperties props, java.util.Optional<DockerOss> cloud) {
        super(props);
        this.cloud = cloud;
        base = props.getPublicDomain();
    }

    @Bean @Order(1)
    SecurityFilterChain localFiles(HttpSecurity http) throws Exception {
        return http.securityMatcher("/api/local-files/**", "/zg-demo/**")
                .csrf(c -> c.disable()).authorizeHttpRequests(a -> a
                    .requestMatchers(HttpMethod.GET, "/api/local-files/**", "/zg-demo/**").permitAll()
                    .requestMatchers(HttpMethod.PUT, "/api/local-files/**").permitAll()
                    .anyRequest().denyAll()).build();
    }

    private Path file(String key) {
        if (!key.matches("posts/[0-9]+/content\\.(md|txt)|(?:posts/[0-9]+/images/[0-9]{8}/[a-f0-9]{8}|avatars/[a-f0-9-]+)\\.(jpg|jpeg|png|webp|gif)"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return root.resolve(key);
    }

    @Override
    public String generatePresignedPutUrl(String key, String type, int seconds) {
        file(key);
        String ticket = UUID.randomUUID().toString();
        tickets.put(ticket, key);
        return base + "/" + key + "?ticket=" + ticket;
    }

    private String write(Path path, byte[] body) throws IOException {
        if (body.length > 10 * 1024 * 1024) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        if (cloud.isPresent()) return cloud.get().put(root.relativize(path).toString().replace('\\','/'),body);
        Files.createDirectories(path.getParent());
        Files.write(path, body);
        return UUID.randomUUID().toString();
    }

    @Override
    public String uploadAvatar(long uid, MultipartFile image) {
        String suffix = switch (String.valueOf(image.getContentType())) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            default -> throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        };
        String key = "avatars/" + UUID.randomUUID() + "." + suffix;
        try { write(file(key), image.getBytes()); }
        catch (IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR); }
        return base + "/" + key;
    }

    @PutMapping("/api/local-files/{*path}")
    public ResponseEntity<Void> put(@PathVariable("path") String path, @RequestParam("ticket") String ticket,
                                    HttpServletRequest request) throws IOException {
        String key = path.substring(1);
        if (!tickets.asMap().remove(ticket, key)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        String etag = write(file(key), request.getInputStream().readNBytes(10 * 1024 * 1024 + 1));
        return ResponseEntity.ok().eTag(etag).build();
    }

    @GetMapping("/zg-demo/{*path}")
    public ResponseEntity<byte[]> demo(@PathVariable("path") String path) {
        if (cloud.isEmpty() || !path.matches("/(cover-[0-9]+|avatars/[1-6]-demo)[.]svg"))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/svg+xml"))
            .body(cloud.get().get("zg-demo"+path));
    }

    @GetMapping("/api/local-files/{*path}")
    public ResponseEntity<byte[]> get(@PathVariable("path") String path) throws IOException {
        Path source = file(path.substring(1));
        if (cloud.isEmpty() && !Files.isRegularFile(source)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        MediaType type = path.endsWith(".md") ? MediaType.parseMediaType("text/markdown;charset=UTF-8")
                : MediaTypeFactory.getMediaType(path).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok().contentType(type).body(cloud.isPresent() ? cloud.get().get(path.substring(1)) : Files.readAllBytes(source));
    }
}
