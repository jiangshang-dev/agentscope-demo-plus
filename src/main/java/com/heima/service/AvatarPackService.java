package com.heima.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.heima.avatar.AvatarResourceEntity;
import com.heima.mapper.AvatarResourceMapper;
import com.heima.service.RustFsStorageService.StoredObject;
import com.heima.avatar.config.AvatarPackProperties;
import com.heima.avatar.pack.SequencePackRequest;
import com.heima.avatar.pack.SequencePackResult;
import com.heima.avatar.pack.SequencePackService;
import com.heima.dto.AvatarDtos;
import com.heima.params.AvatarPackParam;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
public class AvatarPackService {
    private final SequencePackService sequencePackService;
    private final AvatarResourceMapper mapper;
    private final RustFsStorageService storage;
    private final AvatarPackProperties properties;

    /**
     * 直接上传已有 PAG，文件流进入 RustFS，MySQL 仅保存元数据。
     */
    public AvatarDtos.AvatarVo upload(MultipartFile file, String name, Boolean loop, String remark) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 PAG 文件");
        }
        String originalName = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "avatar.pag";
        if (!originalName.toLowerCase().endsWith(".pag")) {
            throw new IllegalArgumentException("只支持 .pag 数字人文件");
        }
        if (file.getSize() > properties.getMaxPagBytes()) {
            throw new IllegalArgumentException("PAG 文件不能超过 " + properties.getMaxPagBytes() / 1024 / 1024 + "MB");
        }
        String displayName = resolveName(name, originalName.replaceFirst("(?i)\\.pag$", ""));
        String key = properties.getObjectPrefix() + "/uploads/"
                + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "/"
                + UUID.randomUUID().toString().replace("-", "") + ".pag";
        storage.upload(key, file::getInputStream, file.getSize(), "application/octet-stream");

        AvatarResourceEntity entity = new AvatarResourceEntity();
        entity.setName(displayName);
        entity.setFileName(originalName);
        entity.setActionName(displayName);
        entity.setSourceType("UPLOAD");
        entity.setObjectKey(key);
        entity.setFileSize(file.getSize());
        entity.setLoopPlay(loop == null || loop);
        entity.setEnabled(true);
        entity.setRemark(remark);
        entity.setCreatedAt(System.currentTimeMillis());
        entity.setUpdatedAt(entity.getCreatedAt());
        try {
            mapper.insert(entity);
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
        return toVo(entity);
    }

    /**
     * 序列帧 ZIP 转 PAG，并上传 PAG、ZIP、封面到 RustFS。
     */
    public SequencePackResult pack(MultipartFile file, AvatarPackParam param) {
        long start = System.currentTimeMillis();
        SequencePackRequest request = new SequencePackRequest(
                param.getLoop() == null || param.getLoop(), param.getActionName(), param.getExhibitId(), param.getFps());
        SequencePackResult packed = sequencePackService.pack(file, request);
        if (!packed.converted() || !StringUtils.hasText(packed.pagRelativeUrl())) {
            return packed;
        }

        AvatarResourceEntity entity = new AvatarResourceEntity();
        entity.setName(packed.actionName());
        entity.setFileName(packed.actionName() + ".pag");
        entity.setActionName(packed.actionName());
        entity.setExhibitId(packed.exhibitId());
        entity.setSourceType("SEQUENCE");
        entity.setObjectKey(packed.pagRelativeUrl());
        entity.setZipKey(packed.relativeUrl());
        entity.setCoverKey(packed.coverRelativeUrl());
        entity.setFileSize(storage.size(packed.pagRelativeUrl()));
        entity.setWidth(packed.width());
        entity.setHeight(packed.height());
        entity.setFps(packed.fps());
        entity.setFrameCount(packed.frameCount());
        entity.setDuration(packed.duration());
        entity.setLoopPlay(packed.loop());
        entity.setEnabled(true);
        entity.setCreatedAt(System.currentTimeMillis());
        entity.setUpdatedAt(entity.getCreatedAt());
        try {
            mapper.insert(entity);
        } catch (RuntimeException e) {
            deleteObjects(entity);
            throw e;
        }
        log.info("数字人序列帧打包并入库完成：avatarId={}, elapsed={}ms", entity.getId(), System.currentTimeMillis() - start);
        return withResource(packed, entity);
    }

    public List<AvatarDtos.AvatarVo> list() {
        return mapper.selectList(new LambdaQueryWrapper<AvatarResourceEntity>()
                        .orderByDesc(AvatarResourceEntity::getCreatedAt))
                .stream().map(this::toVo).toList();
    }

    public AvatarResourceEntity require(Long id) {
        AvatarResourceEntity entity = mapper.selectById(id);
        if (entity == null) {
            throw new IllegalArgumentException("数字人资源不存在或已删除");
        }
        return entity;
    }

    public AvatarDtos.AvatarVo update(Long id, AvatarDtos.AvatarSaveRequest request) {
        AvatarResourceEntity entity = require(id);
        if (request.getName() != null) {
            entity.setName(resolveName(request.getName(), entity.getName()));
        }
        if (request.getLoopPlay() != null) {
            entity.setLoopPlay(request.getLoopPlay());
        }
        if (request.getEnabled() != null) {
            entity.setEnabled(request.getEnabled());
        }
        if (request.getRemark() != null) {
            entity.setRemark(request.getRemark());
        }
        entity.setUpdatedAt(System.currentTimeMillis());
        mapper.updateById(entity);
        return toVo(entity);
    }

    public void delete(Long id) {
        AvatarResourceEntity entity = require(id);
        deleteObjects(entity);
        mapper.deleteById(entity.getId());
    }

    public ContentPayload openContent(Long id) {
        AvatarResourceEntity entity = require(id);
        String fileName = StringUtils.hasText(entity.getFileName()) ? entity.getFileName() : entity.getName() + ".pag";
        return new ContentPayload(storage.open(entity.getObjectKey()), fileName);
    }

    public ContentPayload openCover(Long id) {
        AvatarResourceEntity entity = require(id);
        if (!StringUtils.hasText(entity.getCoverKey())) {
            throw new IllegalArgumentException("该资源没有封面");
        }
        return new ContentPayload(storage.open(entity.getCoverKey()), entity.getName() + "-cover.png");
    }

    public AvatarDtos.StorageStatusVo testStorage() {
        return storage.testConnection();
    }

    public AvatarDtos.AvatarVo toVo(AvatarResourceEntity entity) {
        return AvatarDtos.AvatarVo.builder()
                .id(entity.getId()).name(entity.getName()).fileName(entity.getFileName())
                .actionName(entity.getActionName()).exhibitId(entity.getExhibitId())
                .sourceType(entity.getSourceType()).fileSize(entity.getFileSize())
                .width(entity.getWidth()).height(entity.getHeight()).fps(entity.getFps())
                .frameCount(entity.getFrameCount()).duration(entity.getDuration())
                .loopPlay(entity.getLoopPlay()).enabled(entity.getEnabled()).remark(entity.getRemark())
                .createdAt(entity.getCreatedAt()).updatedAt(entity.getUpdatedAt())
                .contentUrl("/api/avatars/" + entity.getId() + "/content")
                .downloadUrl("/api/avatars/" + entity.getId() + "/content?download=true")
                .coverUrl(StringUtils.hasText(entity.getCoverKey())
                        ? "/api/avatars/" + entity.getId() + "/cover" : null)
                .build();
    }

    private SequencePackResult withResource(SequencePackResult packed, AvatarResourceEntity entity) {
        return new SequencePackResult(packed.exhibitId(), String.valueOf(entity.getId()), packed.actionName(),
                packed.loop(), packed.fps(), packed.converted(), packed.relativeUrl(), packed.fileUrl(),
                packed.pagRelativeUrl(), "/api/avatars/" + entity.getId() + "/content",
                packed.coverRelativeUrl(), "/api/avatars/" + entity.getId() + "/cover",
                packed.frameCount(), packed.width(), packed.height(), packed.duration(), packed.warnings());
    }

    private void deleteObjects(AvatarResourceEntity entity) {
        Set<String> keys = new LinkedHashSet<>();
        if (StringUtils.hasText(entity.getObjectKey())) keys.add(entity.getObjectKey());
        if (StringUtils.hasText(entity.getZipKey())) keys.add(entity.getZipKey());
        if (StringUtils.hasText(entity.getCoverKey())) keys.add(entity.getCoverKey());
        for (String key : keys) {
            storage.delete(key);
        }
    }

    private static String resolveName(String requested, String fallback) {
        String value = StringUtils.hasText(requested) ? requested.strip() : fallback;
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("数字人名称不能为空");
        }
        if (value.length() > 128) {
            throw new IllegalArgumentException("数字人名称不能超过 128 个字符");
        }
        return value;
    }

    public record ContentPayload(StoredObject object, String fileName) {
    }
}
