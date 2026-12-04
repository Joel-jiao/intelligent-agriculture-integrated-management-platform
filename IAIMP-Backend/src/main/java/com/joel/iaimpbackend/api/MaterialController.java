package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Material;
import com.joel.iaimpbackend.mapper.MaterialMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/farm/materials")
@Tag(name = "农资库存")
public class MaterialController extends BaseCrudController<Material> {

    private final MaterialMapper mapper;
    private final NaturalKeyGenerator generator;

    public MaterialController(MaterialMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增农资")
    public ApiResult<Material> create(@RequestBody Material material) {
        material.setCode(generator.next("materials.code", "materials", "code", "MAT-", 2, false));
        mapper.insert(material);
        return ApiResult.ok(material);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新农资")
    public ApiResult<Material> update(@PathVariable Long id, @RequestBody Material material) {
        material.setId(id);
        assertUpdated(mapper.updateById(material), id);
        return ApiResult.ok(mapper.selectById(id));
    }

    @PostMapping("/{id}/adjust")
    @Operation(summary = "库存增减", description = "delta 正数增加、负数扣减，不允许扣成负数")
    public ApiResult<Material> adjust(@PathVariable Long id, @RequestParam int delta) {
        Material material = mapper.selectById(id);
        if (material == null) {
            throw ApiException.notFound("记录不存在");
        }
        int current = material.getStock() == null ? 0 : material.getStock();
        if (current + delta < 0) {
            throw ApiException.badRequest("库存不足：当前 " + current + "，本次需要 " + Math.abs(delta));
        }
        material.setStock(current + delta);
        mapper.updateById(material);
        return ApiResult.ok(mapper.selectById(id));
    }
}
