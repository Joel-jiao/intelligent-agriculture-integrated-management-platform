package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.FarmerPlot;
import com.joel.iaimpbackend.entity.Plot;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.FarmerPlotMapper;
import com.joel.iaimpbackend.mapper.PlotMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/farm/farmer-plots")
@Tag(name = "农户地块与审核")
public class FarmerPlotController extends BaseCrudController<FarmerPlot> {

    private final FarmerPlotMapper mapper;
    private final PlotMapper plotMapper;
    private final UserMapper userMapper;
    private final NaturalKeyGenerator generator;

    public FarmerPlotController(FarmerPlotMapper mapper, PlotMapper plotMapper,
                                UserMapper userMapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.plotMapper = plotMapper;
        this.userMapper = userMapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "农户提交地块", description = "服务端强制 status=待审核、ownerId=当前用户")
    public ApiResult<FarmerPlot> submit(@RequestBody FarmerPlot plot) {
        CurrentUser.User current = CurrentUser.get();
        if (current == null) {
            throw ApiException.unauthorized("未登录");
        }
        User owner = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getAccount, current.account()));
        plot.setOwnerId(owner == null ? null : owner.getId());
        plot.setAuditStatus("待审核");
        plot.setRejectReason(null);
        plot.setSubmittedAt(LocalDateTime.now());
        mapper.insert(plot);
        return ApiResult.ok(plot);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "审核地块", description = "审核通过时自动生成正式地块并回填 plotId")
    @Transactional
    public ApiResult<FarmerPlot> audit(@PathVariable Long id, @RequestBody FarmerPlot patch) {
        FarmerPlot existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        if ("已通过".equals(patch.getAuditStatus()) && existing.getPlotId() == null) {
            Plot plot = new Plot();
            plot.setCode(generator.next("plots.code", "plots", "code", "P-", 2, false));
            plot.setName(existing.getName());
            plot.setCrop(existing.getCrop());
            plot.setVariety(existing.getVariety());
            plot.setArea(existing.getArea());
            plot.setGreenhouse(existing.getGreenhouse());
            plot.setPlantedAt(existing.getPlantedAt());
            plot.setExpectedHarvest(existing.getExpectedHarvest());
            plot.setStatus("正常");
            plot.setPolygon(existing.getPolygon());
            plotMapper.insert(plot);
            patch.setPlotId(plot.getId());
        }
        patch.setId(id);
        assertUpdated(mapper.updateById(patch), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
