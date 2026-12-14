package com.heima.avatar.config;

import java.net.URI;
import java.time.Duration;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(RustFsConfiguration.Properties.class)
public class RustFsConfiguration {

    @Data
    @ConfigurationProperties(prefix = "avatar.rustfs")
    public static class Properties {
        private String endpoint = "http://localhost:9006";
        private String region = "us-east-1";
        private String bucket = "agentscope-avatar";
        private String accessKey = "rustfsadmin";
        private String secretKey = "rustfsadmin";
        private boolean pathStyle = true;
        private boolean autoCreateBucket = true;
        private long presignSeconds = 3600;
    }

    @Bean(destroyMethod = "close")
    public S3Client rustFsS3Client(Properties properties) {
        return S3Client.builder()
                .endpointOverride(URI.create(properties.getEndpoint()))
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentials(properties))
                .httpClientBuilder(ApacheHttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(5))
                        .socketTimeout(Duration.ofSeconds(30)))
                .overrideConfiguration(builder -> builder
                        .apiCallAttemptTimeout(Duration.ofSeconds(45))
                        .apiCallTimeout(Duration.ofMinutes(3)))
                .serviceConfiguration(s3Configuration(properties))
                .build();
    }

    @Bean(destroyMethod = "close")
    public S3Presigner rustFsS3Presigner(Properties properties) {
        return S3Presigner.builder()
                .endpointOverride(URI.create(properties.getEndpoint()))
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentials(properties))
                .serviceConfiguration(s3Configuration(properties))
                .build();
    }

    private static StaticCredentialsProvider credentials(Properties properties) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey()));
    }

    private static S3Configuration s3Configuration(Properties properties) {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(properties.isPathStyle())
                // RustFS/MinIO 的本地兼容服务统一使用固定长度上传，避免 aws-chunked 差异
                .chunkedEncodingEnabled(false)
                .build();
    }
}
