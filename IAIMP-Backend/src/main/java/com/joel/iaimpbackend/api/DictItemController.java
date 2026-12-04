package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.DictItem;
import com.joel.iaimpbackend.mapper.DictItemMapper;import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/dict-items")
@Tag(name = "字典项")
public class DictItemController extends BaseCrudController<DictItem> {

    private final DictItemMapper mapper;
    public DictItemController(DictItemMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "新增字典项")
    public ApiResult<DictItem> create(@RequestBody DictItem entity) {
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新字典项")
    public ApiResult<DictItem> update(@PathVariable Long id, @RequestBody DictItem entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}