package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.FarmerPlot;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.FarmerPlotMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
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

import java.time.LocalDateTime;

/**
 * 农户地块自助：只允许操作本人申报。
 *
 * <p>与管理员审核接口 {@code /farm/farmer-plots} 分离：
 * 考生（app 门户）只能看自己的记录，提交/重提时 ownerId、审核状态与时间全部由服务端强制。
 */
@RestController
@RequestMapping("/api/v1/farmer/plots")
@Tag(name = "农户地块自助")
public class FarmerPlotSelfController {

    private final FarmerPlotMapper mapper;
    private final UserMapper userMapper;

    public FarmerPlotSelfController(FarmerPlotMapper mapper, UserMapper userMapper) {
        this.mapper = mapper;
        this.userMapper = userMapper;
    }

    @GetMapping
    @Operation(summary = "我的地块申报（仅本人）")
    public ApiResult<PageResult<FarmerPlot>> page(@RequestParam(defaultValue = "1") long page,
                                                  @RequestParam(defaultValue = "10") long size) {
        User owner = currentUser();
        IPage<FarmerPlot> result = mapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)),
                new LambdaQueryWrapper<FarmerPlot>()
                        .eq(FarmerPlot::getOwnerId, owner.getId())
                        .orderByDesc(FarmerPlot::getSubmittedAt));
        return ApiResult.ok(PageResult.of(result));
    }

    @PostMapping
    @Operation(summary = "提交地块申报")
    public ApiResult<FarmerPlot> submit(@RequestBody FarmerPlot plot) {
        plot.setId(null);
        plot.setOwnerId(currentUser().getId());
        plot.setPlotId(null);
        plot.setAuditStatus("待审核");
        plot.setRejectReason(null);
        plot.setSubmittedAt(LocalDateTime.now());
        mapper.insert(plot);
        return ApiResult.ok(plot);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "重新提交（仅本人，强制回待审核）")
    public ApiResult<FarmerPlot> resubmit(@PathVariable Long id, @RequestBody FarmerPlot patch) {
        FarmerPlot existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("申报记录不存在");
        }
        User owner = currentUser();
        if (!owner.getId().equals(existing.getOwnerId())) {
            throw ApiException.forbidden("只能修改本人的地块申报");
        }
        if (patch.getName() != null) existing.setName(patch.getName());
        if (patch.getCrop() != null) existing.setCrop(patch.getCrop());
        if (patch.getVariety() != null) existing.setVariety(patch.getVariety());
        if (patch.getArea() != null) existing.setArea(patch.getArea());
        if (patch.getGreenhouse() != null) existing.setGreenhouse(patch.getGreenhouse());
        if (patch.getPlantedAt() != null) existing.setPlantedAt(patch.getPlantedAt());
        if (patch.getExpectedHarvest() != null) existing.setExpectedHarvest(patch.getExpectedHarvest());
        if (patch.getPolygon() != null) existing.setPolygon(patch.getPolygon());
        existing.setAuditStatus("待审核");
        existing.setRejectReason(null);
        existing.setSubmittedAt(LocalDateTime.now());
        if (mapper.updateById(existing) == 0) {
            throw ApiException.conflict("记录已被他人修改，请刷新后重试");
        }
        return ApiResult.ok(mapper.selectById(id));
    }

    private User currentUser() {
        CurrentUser.User user = CurrentUser.get();
        if (user == null) {
            throw ApiException.unauthorized("未登录");
        }
        User row = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getAccount, user.account()));
        if (row == null) {
            throw ApiException.forbidden("账号不存在或已停用");
        }
        return row;
    }
}
