package com.heima.controller;

import com.heima.dto.ChatDtos.ApiResponse;
import com.heima.dto.ModelDtos;
import com.heima.llm.OpenAiCompatibleClient;
import java.util.List;

import com.heima.config.LlmModelConfig;
import com.heima.service.LlmModelConfigService;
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

/**
 * 大模型配置接口：列表 / 新增 / 编辑 / 删除 / 测试 / 上下线 / 设默认。
 */
@RestController
@RequestMapping("/api/models")
@RequiredArgsConstructor
public class LlmModelConfigController {

    private final LlmModelConfigService service;
    private final OpenAiCompatibleClient client;

    /** 列表：type 可过滤 chat/embedding/tts/vl，enabled 可过滤上下线 */
    @GetMapping
    public ApiResponse<List<ModelDtos.ModelVo>> list(
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "enabled", required = false) Boolean enabled) {
        List<ModelDtos.ModelVo> list = service.list(type, enabled).stream().map(service::toVo).toList();
        return ApiResponse.ok(list);
    }

    /** 模型类型选项（新增表单下拉使用） */
    @GetMapping("/types")
    public ApiResponse<List<ModelDtos.OptionVo>> types() {
        return ApiResponse.ok(ModelDtos.TYPES);
    }

    /** 详情 */
    @GetMapping("/{id}")
    public ApiResponse<ModelDtos.ModelVo> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.toVo(service.require(id)));
    }

    /** 新增 */
    @PostMapping
    public ApiResponse<ModelDtos.ModelVo> create(@RequestBody ModelDtos.ModelSaveRequest request) {
        return ApiResponse.ok(service.toVo(service.create(request)));
    }

    /** 编辑（apiKey 留空表示不修改） */
    @PutMapping("/{id}")
    public ApiResponse<ModelDtos.ModelVo> update(
            @PathVariable Long id, @RequestBody ModelDtos.ModelSaveRequest request) {
        return ApiResponse.ok(service.toVo(service.update(id, request)));
    }

    /** 删除 */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }

    /** 连通性测试 */
    @PostMapping("/{id}/test")
    public ApiResponse<ModelDtos.TestResultVo> test(@PathVariable Long id) {
        return ApiResponse.ok(client.test(service.require(id)));
    }

    /** 上线 / 下线 */
    @PostMapping("/{id}/enabled")
    public ApiResponse<ModelDtos.ModelVo> setEnabled(
            @PathVariable Long id, @RequestParam("enabled") boolean enabled) {
        return ApiResponse.ok(service.toVo(service.setEnabled(id, enabled)));
    }

    /** 激活：先真实调用一次，成功后才设为同类型默认模型并自动上线 */
    @PostMapping("/{id}/default")
    public ApiResponse<ModelDtos.ModelVo> setDefault(@PathVariable Long id) {
        LlmModelConfig config = service.require(id);
        ModelDtos.TestResultVo test = client.test(config);
        if (!test.isSuccess()) {
            throw new IllegalArgumentException("模型调用测试失败，未激活：" + test.getMessage());
        }
        return ApiResponse.ok(service.toVo(service.setDefault(id)));
    }
}
