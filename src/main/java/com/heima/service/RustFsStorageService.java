package com.heima.service;

import com.heima.avatar.config.RustFsConfiguration.Properties;
import com.heima.common.exception.ServiceException;
import com.heima.dto.AvatarDtos;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/** 基于 AWS S3 SDK 访问 RustFS，业务代码不依赖 MinIO 客户端。 */
@Service
@RequiredArgsConstructor
public class RustFsStorageService {
    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final Properties properties;
    private volatile boolean bucketReady;

    public void upload(String key, StreamSupplier input, long size, String contentType) {
        String objectKey = normalizeKey(key);
        ensureBucket();
        String mimeType = contentType == null ? "application/octet-stream" : contentType;
        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(objectKey)
                    .contentLength(size)
                    .contentType(mimeType)
                    .build();
            // SigV4 签名会先读取请求体，每次提供新流可避免文件流签名后停留在 EOF。
            s3Client.putObject(request, RequestBody.fromContentProvider(() -> {
                try {
                    return input.open();
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }, size, mimeType));
        } catch (java.io.UncheckedIOException e) {
            throw new ServiceException("读取上传文件失败：" + e.getCause().getMessage(), e);
        } catch (S3Exception e) {
            throw failure("RustFS 上传失败", e);
        }
    }

    @FunctionalInterface
    public interface StreamSupplier {
        InputStream open() throws IOException;
    }

    public StoredObject open(String key) {
        String objectKey = normalizeKey(key);
        ensureBucket();
        try {
            GetObjectRequest request = GetObjectRequest.builder()
                    .bucket(properties.getBucket()).key(objectKey).build();
            ResponseInputStream<GetObjectResponse> input = s3Client.getObject(request);
            GetObjectResponse response = input.response();
            return new StoredObject(input, response.contentLength(), response.contentType());
        } catch (NoSuchKeyException e) {
            throw new ServiceException("对象存储中的文件不存在");
        } catch (S3Exception e) {
            throw failure("RustFS 文件读取失败", e);
        }
    }

    public long size(String key) {
        ensureBucket();
        try {
            return s3Client.headObject(HeadObjectRequest.builder()
                            .bucket(properties.getBucket()).key(normalizeKey(key)).build())
                    .contentLength();
        } catch (S3Exception e) {
            throw failure("RustFS 文件信息读取失败", e);
        }
    }

    public String presign(String key) {
        ensureBucket();
        try {
            GetObjectRequest get = GetObjectRequest.builder()
                    .bucket(properties.getBucket()).key(normalizeKey(key)).build();
            GetObjectPresignRequest request = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(Math.max(60, properties.getPresignSeconds())))
                    .getObjectRequest(get)
                    .build();
            return s3Presigner.presignGetObject(request).url().toString();
        } catch (S3Exception e) {
            throw failure("RustFS 临时地址生成失败", e);
        }
    }

    public void delete(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        ensureBucket();
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(properties.getBucket()).key(normalizeKey(key)).build());
        } catch (S3Exception e) {
            throw failure("RustFS 文件删除失败", e);
        }
    }

    public AvatarDtos.StorageStatusVo testConnection() {
        try {
            ensureBucket();
            s3Client.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(properties.getBucket()).maxKeys(1).build());
            return AvatarDtos.StorageStatusVo.builder()
                    .endpoint(properties.getEndpoint()).bucket(properties.getBucket())
                    .connected(true).message("RustFS 连接成功").build();
        } catch (RuntimeException e) {
            return AvatarDtos.StorageStatusVo.builder()
                    .endpoint(properties.getEndpoint()).bucket(properties.getBucket())
                    .connected(false).message(e.getMessage()).build();
        }
    }

    /** 首次使用时检查并创建桶，RustFS 未启动不会拖垮整个应用。 */
    private void ensureBucket() {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (bucketReady) {
                return;
            }
            try {
                s3Client.headBucket(HeadBucketRequest.builder().bucket(properties.getBucket()).build());
            } catch (S3Exception e) {
                if (e.statusCode() != 404 || !properties.isAutoCreateBucket()) {
                    throw failure("RustFS 存储桶不可用", e);
                }
                try {
                    s3Client.createBucket(CreateBucketRequest.builder().bucket(properties.getBucket()).build());
                } catch (S3Exception createError) {
                    if (createError.statusCode() != 409) {
                        throw failure("RustFS 存储桶创建失败", createError);
                    }
                }
            }
            bucketReady = true;
        }
    }

    private static String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("对象键不能为空");
        }
        String normalized = key.replace('\\', '/').replaceAll("^/+", "");
        if (normalized.contains("../") || normalized.contains("/..") || normalized.equals("..")) {
            throw new IllegalArgumentException("对象键不合法");
        }
        return normalized;
    }

    private static ServiceException failure(String action, S3Exception error) {
        String detail = error.awsErrorDetails() == null ? error.getMessage()
                : error.awsErrorDetails().errorMessage();
        return new ServiceException(action + "：" + detail, error);
    }

    public record StoredObject(InputStream input, long contentLength, String contentType)
            implements AutoCloseable {
        @Override
        public void close() throws IOException {
            input.close();
        }
    }
}
