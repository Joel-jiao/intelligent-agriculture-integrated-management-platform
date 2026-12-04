package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.WorkOrder;
import com.joel.iaimpbackend.entity.WorkOrderExecution;
import com.joel.iaimpbackend.mapper.WorkOrderExecutionMapper;
import com.joel.iaimpbackend.mapper.WorkOrderMapper;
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

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/farm/work-order-executions")
@Tag(name = "工单执行明细")
public class WorkOrderExecutionController extends BaseCrudController<WorkOrderExecution> {

    private final WorkOrderExecutionMapper mapper;
    private final WorkOrderMapper workOrderMapper;
    private final DataScopeService dataScope;

    public WorkOrderExecutionController(WorkOrderExecutionMapper mapper, WorkOrderMapper workOrderMapper,
                                        DataScopeService dataScope) {
        super(mapper);
        this.mapper = mapper;
        this.workOrderMapper = workOrderMapper;
        this.dataScope = dataScope;
    }

    /** 农户只看本人地块工单的执行记录（按工单 id 反查范围） */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<WorkOrderExecution>> page(@RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope == null) {
            return pageWith(new LambdaQueryWrapper<>(), page, size);
        }
        if (scope.isEmpty()) {
            return emptyPage(page, size);
        }
        List<Long> orderIds = workOrderMapper.selectList(
                        new LambdaQueryWrapper<WorkOrder>().in(WorkOrder::getPlotId, scope))
                .stream().map(WorkOrder::getId).toList();
        if (orderIds.isEmpty()) {
            return emptyPage(page, size);
        }
        return pageWith(new LambdaQueryWrapper<WorkOrderExecution>()
                .in(WorkOrderExecution::getWorkOrderId, orderIds), page, size);
    }

    @Override
    protected boolean isVisible(WorkOrderExecution execution) {
        Set<Long> scope = dataScope.plotIds();
        if (scope == null) {
            return true;
        }
        WorkOrder order = execution.getWorkOrderId() == null ? null
                : workOrderMapper.selectById(execution.getWorkOrderId());
        return order != null && scope.contains(order.getPlotId());
    }

    @PostMapping
    @Operation(summary = "新增执行明细")
    public ApiResult<WorkOrderExecution> create(@RequestBody WorkOrderExecution execution) {
        if (execution.getWorkOrderId() == null) {
            throw ApiException.badRequest("缺少工单编号");
        }
        WorkOrder order = workOrderMapper.selectById(execution.getWorkOrderId());
        if (order == null) {
            throw ApiException.notFound("工单不存在");
        }
        dataScope.assertPlotAllowed(order.getPlotId());
        mapper.insert(execution);
        return ApiResult.ok(execution);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新执行明细")
    public ApiResult<WorkOrderExecution> update(@PathVariable Long id, @RequestBody WorkOrderExecution execution) {
        WorkOrderExecution existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        WorkOrder order = existing.getWorkOrderId() == null ? null
                : workOrderMapper.selectById(existing.getWorkOrderId());
        if (order == null) {
            throw ApiException.notFound("工单不存在");
        }
        dataScope.assertPlotAllowed(order.getPlotId());
        execution.setId(id);
        if (mapper.updateById(execution) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}
