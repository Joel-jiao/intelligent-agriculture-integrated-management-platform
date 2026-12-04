package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Plot;
import com.joel.iaimpbackend.mapper.PlotMapper;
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
@RequestMapping("/api/v1/farm/plots")
@Tag(name = "地块")
public class PlotController extends BaseCrudController<Plot> {

    private final PlotMapper mapper;
    private final NaturalKeyGenerator generator;

    public PlotController(PlotMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增地块")
    public ApiResult<Plot> create(@RequestBody Plot plot) {
        plot.setCode(generator.next("plots.code", "plots", "code", "P-", 2, false));
        mapper.insert(plot);
        return ApiResult.ok(plot);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新地块")
    public ApiResult<Plot> update(@PathVariable Long id, @RequestBody Plot plot) {
        plot.setId(id);
        assertUpdated(mapper.updateById(plot), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
