package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Plot;
import com.joel.iaimpbackend.mapper.PlotMapper;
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

import java.util.Set;

@RestController
@RequestMapping("/api/v1/farm/plots")
@Tag(name = "地块")
public class PlotController extends BaseCrudController<Plot> {

    private final PlotMapper mapper;
    private final NaturalKeyGenerator generator;
    private final DataScopeService dataScope;

    public PlotController(PlotMapper mapper, NaturalKeyGenerator generator, DataScopeService dataScope) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
        this.dataScope = dataScope;
    }

    /** 农户只看 plotScope 内地块；管理员/运维/监管不过滤 */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<Plot>> page(@RequestParam(defaultValue = "1") long page,
                                            @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<Plot> wrapper = new LambdaQueryWrapper<>();
        if (scope != null) {
            wrapper.in(Plot::getId, scope);
        }
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(Plot plot) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(plot.getId());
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
