package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.WorkOrder;
import com.joel.iaimpbackend.entity.WorkOrderPhoto;
import com.joel.iaimpbackend.mapper.WorkOrderMapper;
import com.joel.iaimpbackend.mapper.WorkOrderPhotoMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import com.joel.iaimpbackend.support.StateMachine;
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
@RequestMapping("/api/v1/farm/work-orders")
@Tag(name = "农事工单")
public class WorkOrderController extends BaseCrudController<WorkOrder> {

    private final WorkOrderMapper mapper;
    private final WorkOrderPhotoMapper photoMapper;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;
    private final DataScopeService dataScope;

    public WorkOrderController(WorkOrderMapper mapper, WorkOrderPhotoMapper photoMapper,
                               NaturalKeyGenerator generator,
                               StateMachine stateMachine, DataScopeService dataScope) {
        super(mapper);
        this.mapper = mapper;
        this.photoMapper = photoMapper;
        this.generator = generator;
        this.stateMachine = stateMachine;
        this.dataScope = dataScope;
    }

    /** 农户只看本人地块工单 */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<WorkOrder>> page(@RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<WorkOrder> wrapper = new LambdaQueryWrapper<>();
        if (scope != null) {
            wrapper.in(WorkOrder::getPlotId, scope);
        }
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(WorkOrder order) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(order.getPlotId());
    }

    @PostMapping
    @Operation(summary = "新增工单")
    public ApiResult<WorkOrder> create(@RequestBody WorkOrder order) {
        order.setWoNo(generator.next("workOrders.woNo", "workOrders", "woNo", "WO-", 2, true));
        mapper.insert(order);
        return ApiResult.ok(order);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新工单（状态流转受状态机约束）")
    public ApiResult<WorkOrder> update(@PathVariable Long id, @RequestBody WorkOrder order) {
        WorkOrder existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        // 农户只能操作本人 plotScope 内工单；管理员等不过滤
        dataScope.assertPlotAllowed(existing.getPlotId());
        if (order.getStatus() != null) {
            stateMachine.assertTransition("workOrders", existing.getStatus(), order.getStatus());
            // 提交验收门禁：必须至少上传 1 张现场照片（页面文案已承诺）
            if ("待验收".equals(order.getStatus()) && photoMapper.selectCount(
                    new LambdaQueryWrapper<WorkOrderPhoto>().eq(WorkOrderPhoto::getWorkOrderId, id)) == 0) {
                throw ApiException.badRequest("提交验收前需至少上传 1 张现场照片");
            }
        }
        order.setId(id);
        assertUpdated(mapper.updateById(order), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
