package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Batch;
import com.joel.iaimpbackend.entity.TraceTimeline;
import com.joel.iaimpbackend.mapper.BatchMapper;
import com.joel.iaimpbackend.mapper.TraceTimelineMapper;
import com.joel.iaimpbackend.support.TraceScanRateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 公开溯源查询（消费者 H5 使用，无需登录）。
 *
 * <p>与 {@link TraceCodeController#scan} 分工：单品码走 {@code GET /trace/codes/{code}}，
 * 批次号走本控制器。批次视图片段只公开消费者需要的字段，不回传 id / plotId / farmerId 等内部标识。
 */
@RestController
@RequestMapping("/api/v1/trace/public")
@Tag(name = "公开溯源查询")
public class TracePublicController {

    private final BatchMapper batchMapper;
    private final TraceTimelineMapper timelineMapper;
    private final TraceScanRateLimiter rateLimiter;

    public TracePublicController(BatchMapper batchMapper, TraceTimelineMapper timelineMapper,
                                 TraceScanRateLimiter rateLimiter) {
        this.batchMapper = batchMapper;
        this.timelineMapper = timelineMapper;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/batches/{batchNo}")
    @Operation(summary = "按批次号查询", description = "公开接口：按批次号返回批次档案 + 时间线（仅公开字段）")
    public ApiResult<Map<String, Object>> byBatchNo(@PathVariable String batchNo, HttpServletRequest request) {
        rateLimiter.check(TraceCodeController.resolveIp(request), batchNo);
        Batch batch = batchMapper.selectOne(new LambdaQueryWrapper<Batch>()
                .eq(Batch::getBatchNo, batchNo));
        if (batch == null) {
            throw ApiException.notFound("批次不存在");
        }
        List<TraceTimeline> timeline = timelineMapper.selectList(new LambdaQueryWrapper<TraceTimeline>()
                .eq(TraceTimeline::getBatchId, batch.getId())
                .orderByAsc(TraceTimeline::getDate)
                .orderByAsc(TraceTimeline::getId));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("batch", publicView(batch));
        data.put("timeline", timeline);
        return ApiResult.ok(data);
    }

    /** 只输出消费者可见字段（与前端 TraceBatchView 对齐），不暴露内部主键与外键 */
    private static Map<String, Object> publicView(Batch batch) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("batchNo", batch.getBatchNo());
        view.put("crop", batch.getCrop());
        view.put("variety", batch.getVariety());
        view.put("origin", batch.getOrigin());
        view.put("grade", batch.getGrade());
        view.put("weight", batch.getWeight());
        view.put("weightUnit", batch.getWeightUnit());
        view.put("plantedAt", batch.getPlantedAt());
        view.put("harvestedAt", batch.getHarvestedAt());
        view.put("operator", batch.getOperator());
        view.put("status", batch.getStatus());
        return view;
    }
}
