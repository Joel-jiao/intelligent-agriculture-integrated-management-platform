package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Batch;
import com.joel.iaimpbackend.entity.Recall;
import com.joel.iaimpbackend.entity.TraceCode;
import com.joel.iaimpbackend.entity.TraceTimeline;
import com.joel.iaimpbackend.mapper.BatchMapper;
import com.joel.iaimpbackend.mapper.RecallMapper;
import com.joel.iaimpbackend.mapper.TraceCodeMapper;
import com.joel.iaimpbackend.mapper.TraceTimelineMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import com.joel.iaimpbackend.support.StateMachine;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/trace/recalls")
@Tag(name = "产品召回")
public class RecallController extends BaseCrudController<Recall> {

    private final RecallMapper mapper;
    private final BatchMapper batchMapper;
    private final TraceCodeMapper traceCodeMapper;
    private final TraceTimelineMapper timelineMapper;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;

    public RecallController(RecallMapper mapper, BatchMapper batchMapper,
                            TraceCodeMapper traceCodeMapper, TraceTimelineMapper timelineMapper,
                            NaturalKeyGenerator generator, StateMachine stateMachine) {
        super(mapper);
        this.mapper = mapper;
        this.batchMapper = batchMapper;
        this.traceCodeMapper = traceCodeMapper;
        this.timelineMapper = timelineMapper;
        this.generator = generator;
        this.stateMachine = stateMachine;
    }

    @PostMapping
    @Operation(summary = "发起召回（级联：批次置已召回 + 单品码置已作废）")
    @Transactional
    public ApiResult<Recall> create(@RequestBody Recall recall) {
        recall.setNo(generator.next("recalls.no", "recalls", "no", "RC-", 2, false));
        mapper.insert(recall);

        Batch batch = recall.getBatchId() == null ? null : batchMapper.selectById(recall.getBatchId());
        if (batch != null && !"已召回".equals(batch.getStatus())) {
            batch.setStatus("已召回");
            batchMapper.updateById(batch);
        }
        if (recall.getBatchId() != null) {
            List<TraceCode> codes = traceCodeMapper.selectList(
                    new LambdaQueryWrapper<TraceCode>().eq(TraceCode::getBatchId, recall.getBatchId()));
            for (TraceCode code : codes) {
                if (!"已作废".equals(code.getStatus())) {
                    code.setStatus("已作废");
                    traceCodeMapper.updateById(code);
                }
            }

            // 自动写时间线：同批次只保留一条「已召回」（重复召回不再追加节点）
            List<TraceTimeline> nodes = timelineMapper.selectList(new LambdaQueryWrapper<TraceTimeline>()
                    .eq(TraceTimeline::getBatchId, recall.getBatchId())
                    .eq(TraceTimeline::getTitle, "已召回"));
            if (nodes.isEmpty()) {
                TraceTimeline node = new TraceTimeline();
                node.setBatchId(recall.getBatchId());
                node.setDate(LocalDate.now());
                node.setTitle("已召回");
                node.setDesc("召回单号 " + recall.getNo() + "：" + recall.getReason());
                timelineMapper.insert(node);
            }
        }
        return ApiResult.ok(recall);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新召回（状态流转受状态机约束）")
    public ApiResult<Recall> update(@PathVariable Long id, @RequestBody Recall recall) {
        Recall existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (recall.getStatus() != null) {
            stateMachine.assertTransition("recalls", existing.getStatus(), recall.getStatus());
        }
        recall.setId(id);
        assertUpdated(mapper.updateById(recall), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
