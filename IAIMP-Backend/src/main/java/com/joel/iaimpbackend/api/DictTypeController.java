package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.DictType;
import com.joel.iaimpbackend.mapper.DictTypeMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/dict-types")
@Tag(name = "数据字典")
public class DictTypeController extends BaseCrudController<DictType> {

    private final DictTypeMapper mapper;

    public DictTypeController(DictTypeMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "新增字典")
    public ApiResult<DictType> create(@RequestBody DictType dictType) {
        mapper.insert(dictType);
        return ApiResult.ok(dictType);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新字典")
    public ApiResult<DictType> update(@PathVariable Long id, @RequestBody DictType dictType) {
        dictType.setId(id);
        assertUpdated(mapper.updateById(dictType), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
