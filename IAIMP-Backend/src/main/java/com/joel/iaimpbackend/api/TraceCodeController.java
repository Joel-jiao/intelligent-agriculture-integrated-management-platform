package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Batch;
import com.joel.iaimpbackend.entity.Inspection;
import com.joel.iaimpbackend.entity.TraceCode;
import com.joel.iaimpbackend.entity.TraceTimeline;
import com.joel.iaimpbackend.mapper.BatchMapper;
import com.joel.iaimpbackend.mapper.InspectionMapper;
import com.joel.iaimpbackend.mapper.TraceCodeMapper;
import com.joel.iaimpbackend.mapper.TraceTimelineMapper;
import com.joel.iaimpbackend.support.TraceScanRateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/trace/codes")
@Tag(name = "单品溯源码")
public class TraceCodeController {

    private final TraceCodeMapper mapper;
    private final BatchMapper batchMapper;
    private final InspectionMapper inspectionMapper;
    private final TraceTimelineMapper timelineMapper;
    private final TraceScanRateLimiter rateLimiter;

    public TraceCodeController(TraceCodeMapper mapper, BatchMapper batchMapper,
                               InspectionMapper inspectionMapper, TraceTimelineMapper timelineMapper,
                               TraceScanRateLimiter rateLimiter) {
        this.mapper = mapper;
        this.batchMapper = batchMapper;
        this.inspectionMapper = inspectionMapper;
        this.timelineMapper = timelineMapper;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/{code}")
    @Operation(summary = "扫码查询", description = "公开接口：按溯源码返回详情 + 时间线 + 扫码计数")
    public ApiResult<Map<String, Object>> scan(@PathVariable String code, HttpServletRequest request) {
        rateLimiter.check(resolveIp(request), code);
        TraceCode tc = mapper.selectOne(new LambdaQueryWrapper<TraceCode>().eq(TraceCode::getCode, code));
        if (tc == null) {
            throw ApiException.notFound("溯源码不存在");
        }
        tc.setScans(tc.getScans() == null ? 1 : tc.getScans() + 1);
        mapper.updateById(tc);

        Batch batch = tc.getBatchId() == null ? null : batchMapper.selectById(tc.getBatchId());
        List<TraceTimeline> timeline = tc.getBatchId() == null ? List.of()
                : timelineMapper.selectList(new LambdaQueryWrapper<TraceTimeline>()
                        .eq(TraceTimeline::getBatchId, tc.getBatchId())
                        .orderByAsc(TraceTimeline::getDate)
                        .orderByAsc(TraceTimeline::getId));
        return ApiResult.ok(Map.of("code", tc, "batch", batch, "timeline", timeline));
    }

    @PostMapping("/assign")
    @Operation(summary = "赋码", description = "为批次生成指定数量的溯源码；批次已召回或存在不合格检测时拒绝")
    @Transactional
    public ApiResult<List<TraceCode>> assign(@RequestBody Map<String, Object> body) {
        long batchId = ((Number) body.get("batchId")).longValue();
        int count = ((Number) body.getOrDefault("count", 0)).intValue();
        if (count <= 0) {
            throw ApiException.badRequest("赋码数量必须大于 0");
        }
        Batch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            throw ApiException.notFound("批次不存在");
        }
        if ("已召回".equals(batch.getStatus())) {
            throw ApiException.badRequest("批次已召回，不能赋码");
        }
        Long unqualified = inspectionMapper.selectCount(new LambdaQueryWrapper<Inspection>()
                .eq(Inspection::getBatchId, batchId)
                .eq(Inspection::getResult, "不合格"));
        if (unqualified != null && unqualified > 0) {
            throw ApiException.badRequest("存在不合格检测报告，不能赋码");
        }

        List<TraceCode> codes = mapper.selectList(new LambdaQueryWrapper<TraceCode>()
                .eq(TraceCode::getBatchId, batchId)
                .orderByDesc(TraceCode::getSeq));
        int nextSeq = codes.isEmpty() ? 1 : codes.get(0).getSeq() + 1;

        java.util.ArrayList<TraceCode> created = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            TraceCode tc = new TraceCode();
            tc.setBatchId(batchId);
            tc.setSeq(nextSeq + i);
            tc.setCode(batch.getBatchNo() + "-" + String.format("%04d", nextSeq + i));
            tc.setStatus("已赋码");
            tc.setScans(0);
            mapper.insert(tc);
            created.add(tc);
        }

        // 自动写时间线：同批次只保留一条「已赋码」，重复赋码时更新为累计数量
        int totalAssigned = codes.size() + count;
        List<TraceTimeline> nodes = timelineMapper.selectList(new LambdaQueryWrapper<TraceTimeline>()
                .eq(TraceTimeline::getBatchId, batchId)
                .eq(TraceTimeline::getTitle, "已赋码"));
        if (nodes.isEmpty()) {
            TraceTimeline node = new TraceTimeline();
            node.setBatchId(batchId);
            node.setDate(LocalDate.now());
            node.setTitle("已赋码");
            node.setDesc("累计赋码 " + totalAssigned + " 枚");
            timelineMapper.insert(node);
        } else {
            TraceTimeline node = nodes.get(0);
            node.setDesc("累计赋码 " + totalAssigned + " 枚");
            timelineMapper.updateById(node);
        }
        return ApiResult.ok(created);
    }

    /** 取客户端 IP：nginx 透传的 XFF 首段优先，其次 X-Real-IP，最后直连地址（公开查询接口共用） */
    static String resolveIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
