package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Batch;
import com.joel.iaimpbackend.mapper.BatchMapper;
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
@RequestMapping("/api/v1/trace/batches")
@Tag(name = "溯源批次")
public class BatchController extends BaseCrudController<Batch> {

    private final BatchMapper mapper;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;

    public BatchController(BatchMapper mapper, NaturalKeyGenerator generator, StateMachine stateMachine) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
        this.stateMachine = stateMachine;
    }

    @PostMapping
    @Operation(summary = "新增批次")
    public ApiResult<Batch> create(@RequestBody Batch batch) {
        batch.setBatchNo(generator.next("batches.batchNo", "batches", "batchNo", "TB-", 2, false));
        mapper.insert(batch);
        return ApiResult.ok(batch);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新批次（状态流转受状态机约束）")
    public ApiResult<Batch> update(@PathVariable Long id, @RequestBody Batch batch) {
        Batch existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (batch.getStatus() != null) {
            stateMachine.assertTransition("batches", existing.getStatus(), batch.getStatus());
        }
        batch.setId(id);
        assertUpdated(mapper.updateById(batch), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
