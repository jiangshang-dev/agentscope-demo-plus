package com.heima.controller;

import com.heima.dto.ChatDtos.ApiResponse;
import com.heima.dto.KbDtos;

import java.util.List;

import com.heima.service.KnowledgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库接口：知识库管理、文档上传 / 解析 / 预览、检索测试。
 */
@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    /**
     * 知识库列表
     */
    @GetMapping
    public ApiResponse<List<KbDtos.KbVo>> list() {
        return ApiResponse.ok(knowledgeService.list());
    }

    /**
     * 知识库详情
     */
    @GetMapping("/{id}")
    public ApiResponse<KbDtos.KbVo> detail(@PathVariable Long id) {
        return ApiResponse.ok(knowledgeService.detail(id));
    }

    /**
     * 新建知识库
     */
    @PostMapping
    public ApiResponse<KbDtos.KbVo> create(@RequestBody KbDtos.KbSaveRequest request) {
        return ApiResponse.ok(knowledgeService.create(request));
    }

    /**
     * 编辑知识库
     */
    @PutMapping("/{id}")
    public ApiResponse<KbDtos.KbVo> update(
            @PathVariable Long id, @RequestBody KbDtos.KbSaveRequest request) {
        return ApiResponse.ok(knowledgeService.update(id, request));
    }

    /**
     * 删除知识库
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        knowledgeService.delete(id);
        return ApiResponse.ok(null);
    }

    /**
     * 文档列表
     */
    @GetMapping("/{id}/documents")
    public ApiResponse<List<KbDtos.DocVo>> documents(@PathVariable Long id) {
        return ApiResponse.ok(knowledgeService.listDocs(id));
    }

    /**
     * 上传文档并异步解析。
     *
     * @param parseMode auto（默认）/ tika / mineru
     */
    @PostMapping("/{id}/documents")
    public ApiResponse<KbDtos.DocVo> upload(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "parseMode", defaultValue = "auto") String parseMode) {
        return ApiResponse.ok(knowledgeService.upload(id, file, parseMode));
    }

    /**
     * 重新解析
     */
    @PostMapping("/documents/{docId}/reparse")
    public ApiResponse<KbDtos.DocVo> reparse(
            @PathVariable Long docId,
            @RequestParam(value = "parseMode", required = false) String parseMode) {
        return ApiResponse.ok(knowledgeService.reparse(docId, parseMode));
    }

    /**
     * 删除文档
     */
    @DeleteMapping("/documents/{docId}")
    public ApiResponse<Void> deleteDocument(@PathVariable Long docId) {
        knowledgeService.deleteDoc(docId);
        return ApiResponse.ok(null);
    }

    /**
     * 文档详情：解析正文 + 分块
     */
    @GetMapping("/documents/{docId}")
    public ApiResponse<KbDtos.DocDetailVo> documentDetail(@PathVariable Long docId) {
        return ApiResponse.ok(knowledgeService.docDetail(docId));
    }

    /**
     * 重建向量索引：用已有分块正文重新向量化并写入 Milvus
     */
    @PostMapping("/{id}/reindex")
    public ApiResponse<Integer> reindex(@PathVariable Long id) {
        return ApiResponse.ok(knowledgeService.reindex(id));
    }

    /**
     * 检索测试
     */
    @PostMapping("/{id}/search")
    public ApiResponse<KbDtos.SearchResult> search(
            @PathVariable Long id, @RequestBody KbDtos.SearchRequest request) {
        return ApiResponse.ok(knowledgeService.search(id, request));
    }
}
