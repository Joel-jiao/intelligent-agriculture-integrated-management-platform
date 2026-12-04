package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.WorkOrderExecution;
import com.joel.iaimpbackend.mapper.WorkOrderExecutionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/farm/work-order-executions")
@Tag(name = "工单执行明细")
public class WorkOrderExecutionController extends BaseCrudController<WorkOrderExecution> {

    private final WorkOrderExecutionMapper mapper;

    public WorkOrderExecutionController(WorkOrderExecutionMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "新增执行明细")
    public ApiResult<WorkOrderExecution> create(@RequestBody WorkOrderExecution execution) {
        mapper.insert(execution);
        return ApiResult.ok(execution);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新执行明细")
    public ApiResult<WorkOrderExecution> update(@PathVariable Long id, @RequestBody WorkOrderExecution execution) {
        execution.setId(id);
        if (mapper.updateById(execution) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}
