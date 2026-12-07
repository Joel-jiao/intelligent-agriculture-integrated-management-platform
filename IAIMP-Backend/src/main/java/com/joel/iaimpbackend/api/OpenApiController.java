package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.entity.OpenApi;
import com.joel.iaimpbackend.mapper.OpenApiMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/system/open-apis")
@Tag(name = "开放接口")
public class OpenApiController extends BaseCrudController<OpenApi> {

    /** 列表 / 详情统一返回的密钥掩码，真实值只经 {@code GET /{id}/key} */
    private static final String KEY_MASK = "******";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OpenApiMapper mapper;
    private final NaturalKeyGenerator generator;

    public OpenApiController(OpenApiMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增开放接口", description = "访问密钥由服务端生成，客户端传入的 key 会被忽略")
    public ApiResult<OpenApi> create(@RequestBody OpenApi entity) {
        entity.setId(null);
        entity.setVersion(null);
        entity.setNo(generator.next("openApis.no", "openApis", "no", "API-", 2, false));
        entity.setKey(generateKey());
        if (entity.getEnabled() == null) {
            entity.setEnabled(Boolean.TRUE);
        }
        entity.setUpdatedAt(LocalDateTime.now());
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新开放接口", description = "访问密钥不可通过本接口修改")
    public ApiResult<OpenApi> update(@PathVariable Long id, @RequestBody OpenApi entity) {
        entity.setId(id);
        // 密钥由服务端维护：忽略请求体中的 key，避免被覆盖成客户端明文
        entity.setKey(null);
        assertUpdated(mapper.updateById(entity), id);
        return ApiResult.ok(masked(mapper.selectById(id)));
    }

    @Override
    @GetMapping
    @Operation(summary = "分页列表", description = "访问密钥返回掩码，真实值请调用 /{id}/key")
    public ApiResult<PageResult<OpenApi>> page(@RequestParam(defaultValue = "1") long page,
                                               @RequestParam(defaultValue = "10") long size) {
        ApiResult<PageResult<OpenApi>> result = super.page(page, size);
        maskAll(result.getData().getRecords());
        return result;
    }

    @Override
    @GetMapping("/{id}")
    @Operation(summary = "查询详情", description = "访问密钥返回掩码，真实值请调用 /{id}/key")
    public ApiResult<OpenApi> get(@PathVariable Long id) {
        return ApiResult.ok(masked(super.get(id).getData()));
    }

    @GetMapping("/{id}/key")
    @Operation(summary = "查看访问密钥", description = "返回真实密钥，需 OPENAPI 权限")
    public ApiResult<Map<String, String>> key(@PathVariable Long id) {
        OpenApi api = mapper.selectById(id);
        if (api == null) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(Map.of("key", api.getKey() == null ? "" : api.getKey()));
    }

    private static void maskAll(List<OpenApi> records) {
        if (records != null) {
            records.forEach(OpenApiController::masked);
        }
    }

    private static OpenApi masked(OpenApi api) {
        if (api != null) {
            api.setKey(KEY_MASK);
        }
        return api;
    }

    private static String generateKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "ak_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
