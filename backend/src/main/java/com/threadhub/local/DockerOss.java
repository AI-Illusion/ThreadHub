package com.threadhub.local;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.CannedAccessControlList;
import com.threadhub.storage.config.OssProperties;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Cache;
import java.time.Duration;

@Profile("threadhub-docker")
@Component
public class DockerOss {
    private final OSS client;
    private final String bucket;
    @org.springframework.beans.factory.annotation.Value("${oss.prefix:threadhub}")
    private String prefix;
    private final Cache<String,byte[]> cache = Caffeine.newBuilder().maximumWeight(16*1024*1024)
            .weigher((String key, byte[] data) -> data.length).expireAfterWrite(Duration.ofMinutes(5)).build();
    public DockerOss(OssProperties config) {
        var settings = new ClientBuilderConfiguration();
        settings.setConnectionTimeout(5000);
        settings.setSocketTimeout(12000);
        settings.setMaxErrorRetry(1);
        client = new OSSClientBuilder().build("https://" + config.getEndpoint(),
            config.getAccessKeyId(), config.getAccessKeySecret(),settings);
        bucket = config.getBucket();
    }
    @PreDestroy public void shutdown() { client.shutdown(); }

    private String valid(String key) {
        if(!key.matches("posts/[0-9]+/content[.](md|txt)|(?:posts/[0-9]+/images/[0-9]{8}/[a-f0-9]{8}|avatars/[a-f0-9-]+)[.](jpg|jpeg|png|webp|gif)|zg-demo/(cover-[0-9]+|avatars/[1-6]-demo)[.]svg"))
            throw new IllegalArgumentException("Unsupported object key");
        return prefix + "/" + key;
    }
    public String put(String key, byte[] bytes) {
        String object = valid(key);
        var meta = new ObjectMetadata();
        meta.setContentLength(bytes.length);
        meta.setContentType(org.springframework.http.MediaTypeFactory.getMediaType(key)
                .orElse(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM).toString());
        meta.setObjectAcl(CannedAccessControlList.Private);
        var response = client.putObject(bucket,object,new ByteArrayInputStream(bytes),meta);
        cache.invalidate(key);
        return response.getETag();
    }
    public byte[] get(String key) {
        return cache.get(key, k -> {
            try(var obj = client.getObject(bucket,valid(k))) {
                byte[] bytes = obj.getObjectContent().readNBytes(10485761);
                if(bytes.length > 10485760) throw new IOException("Object too large");
                return bytes;
            } catch(IOException e) { throw new UncheckedIOException(e); }
        });
    }
    public String article(long id) {
        return new String(get("posts/"+id+"/content.md"),StandardCharsets.UTF_8);
    }
}