package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.WorkOrder;
import com.joel.iaimpbackend.mapper.WorkOrderMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import com.joel.iaimpbackend.support.StateMachine;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/farm/work-orders")
@Tag(name = "农事工单")
public class WorkOrderController extends BaseCrudController<WorkOrder> {

    private final WorkOrderMapper mapper;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;

    public WorkOrderController(WorkOrderMapper mapper, NaturalKeyGenerator generator, StateMachine stateMachine) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
        this.stateMachine = stateMachine;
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
        if (order.getStatus() != null) {
            stateMachine.assertTransition("workOrders", existing.getStatus(), order.getStatus());
        }
        order.setId(id);
        assertUpdated(mapper.updateById(order), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
