package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.EnergyReading;
import com.joel.iaimpbackend.mapper.EnergyReadingMapper;import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/control/energy-readings")
@Tag(name = "水电计量")
public class EnergyReadingController extends BaseCrudController<EnergyReading> {

    private final EnergyReadingMapper mapper;
    public EnergyReadingController(EnergyReadingMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "新增水电计量")
    public ApiResult<EnergyReading> create(@RequestBody EnergyReading entity) {
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新水电计量")
    public ApiResult<EnergyReading> update(@PathVariable Long id, @RequestBody EnergyReading entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}