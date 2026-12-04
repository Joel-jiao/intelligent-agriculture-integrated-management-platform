package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.OpenApi;
import com.joel.iaimpbackend.mapper.OpenApiMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/open-apis")
@Tag(name = "开放接口")
public class OpenApiController extends BaseCrudController<OpenApi> {

    private final OpenApiMapper mapper;    private final NaturalKeyGenerator generator;

    public OpenApiController(OpenApiMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增开放接口")
    public ApiResult<OpenApi> create(@RequestBody OpenApi entity) {
        entity.setNo(generator.next("openApis.no", "openApis", "no", "API-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新开放接口")
    public ApiResult<OpenApi> update(@PathVariable Long id, @RequestBody OpenApi entity) {
        entity.setId(id);
        assertUpdated(mapper.updateById(entity), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}