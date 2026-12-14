package com.heima.controller;

import com.heima.service.RustFsStorageService.StoredObject;
import com.heima.dto.AvatarDtos;
import com.heima.dto.ChatDtos.ApiResponse;
import com.heima.params.AvatarPackParam;
import com.heima.service.AvatarPackService;
import com.heima.service.AvatarPackService.ContentPayload;

import java.nio.charset.StandardCharsets;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 数字人 PAG 资源管理与序列帧打包接口。
 */
@RestController
@RequestMapping({"/api/avatars", "/console/api/v1/avatar"})
@RequiredArgsConstructor
public class AvatarPackController {
    private final AvatarPackService avatarPackService;

    @GetMapping
    public ApiResponse<List<AvatarDtos.AvatarVo>> list() {
        return ApiResponse.ok(avatarPackService.list());
    }

    @GetMapping("/{id}")
    public ApiResponse<AvatarDtos.AvatarVo> detail(@PathVariable Long id) {
        return ApiResponse.ok(avatarPackService.toVo(avatarPackService.require(id)));
    }

    /**
     * 直接上传已有 PAG。
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AvatarDtos.AvatarVo> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "loop", required = false) Boolean loop,
            @RequestParam(value = "remark", required = false) String remark) {
        return ApiResponse.ok(avatarPackService.upload(file, name, loop, remark));
    }

    /**
     * 序列帧 ZIP → PAG；同时兼容参考项目的原接口路径。
     */
    @PostMapping(value = "/sequence/pack", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<com.heima.avatar.pack.SequencePackResult> pack(
            @RequestPart("file") MultipartFile file,
            @ModelAttribute AvatarPackParam packParam) {
        return ApiResponse.ok(avatarPackService.pack(file, packParam));
    }

    @PutMapping("/{id}")
    public ApiResponse<AvatarDtos.AvatarVo> update(
            @PathVariable Long id, @RequestBody AvatarDtos.AvatarSaveRequest request) {
        return ApiResponse.ok(avatarPackService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        avatarPackService.delete(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/storage/test")
    public ApiResponse<AvatarDtos.StorageStatusVo> testStorage() {
        return ApiResponse.ok(avatarPackService.testStorage());
    }

    /**
     * 同源 PAG 预览/下载流，避免浏览器直连 RustFS 的跨域和签名过期问题。
     */
    @GetMapping("/{id}/content")
    public ResponseEntity<StreamingResponseBody> content(
            @PathVariable Long id,
            @RequestParam(value = "download", defaultValue = "false") boolean download) {
        return stream(avatarPackService.openContent(id), download);
    }

    @GetMapping("/{id}/cover")
    public ResponseEntity<StreamingResponseBody> cover(@PathVariable Long id) {
        return stream(avatarPackService.openCover(id), false);
    }

    private static ResponseEntity<StreamingResponseBody> stream(ContentPayload payload, boolean download) {
        StoredObject object = payload.object();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(
                object.contentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : object.contentType()));
        if (object.contentLength() >= 0) {
            headers.setContentLength(object.contentLength());
        }
        headers.setContentDisposition((download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(payload.fileName(), StandardCharsets.UTF_8).build());
        headers.setCacheControl("private, max-age=300");
        StreamingResponseBody body = output -> {
            try (object) {
                object.input().transferTo(output);
                output.flush();
            }
        };
        return ResponseEntity.ok().headers(headers).body(body);
    }
}
