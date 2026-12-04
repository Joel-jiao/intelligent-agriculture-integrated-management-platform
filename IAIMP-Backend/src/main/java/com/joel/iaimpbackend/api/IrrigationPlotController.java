package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.IrrigationPlot;
import com.joel.iaimpbackend.mapper.IrrigationPlotMapper;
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
@RequestMapping("/api/v1/control/irrigation-plots")
@Tag(name = "灌溉地块")
public class IrrigationPlotController extends BaseCrudController<IrrigationPlot> {

    private final IrrigationPlotMapper mapper;    private final NaturalKeyGenerator generator;

    public IrrigationPlotController(IrrigationPlotMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增灌溉地块")
    public ApiResult<IrrigationPlot> create(@RequestBody IrrigationPlot entity) {
        entity.setNo(generator.next("irrigationPlots.no", "irrigationPlots", "no", "IR-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新灌溉地块")
    public ApiResult<IrrigationPlot> update(@PathVariable Long id, @RequestBody IrrigationPlot entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}