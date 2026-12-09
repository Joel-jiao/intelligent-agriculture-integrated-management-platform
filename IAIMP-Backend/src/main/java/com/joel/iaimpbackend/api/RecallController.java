package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Batch;
import com.joel.iaimpbackend.entity.Plot;
import com.joel.iaimpbackend.entity.Recall;
import com.joel.iaimpbackend.entity.TraceCode;
import com.joel.iaimpbackend.entity.TraceTimeline;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.BatchMapper;
import com.joel.iaimpbackend.mapper.PlotMapper;
import com.joel.iaimpbackend.mapper.RecallMapper;
import com.joel.iaimpbackend.mapper.TraceCodeMapper;
import com.joel.iaimpbackend.mapper.TraceTimelineMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import com.joel.iaimpbackend.support.NotificationWriter;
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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

@RestController
@RequestMapping("/api/v1/trace/recalls")
@Tag(name = "产品召回")
public class RecallController extends BaseCrudController<Recall> {

    private static final String PORTAL_APP = "app";

    private final RecallMapper mapper;
    private final BatchMapper batchMapper;
    private final TraceCodeMapper traceCodeMapper;
    private final TraceTimelineMapper timelineMapper;
    private final PlotMapper plotMapper;
    private final UserMapper userMapper;
    private final NotificationWriter notificationWriter;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;

    public RecallController(RecallMapper mapper, BatchMapper batchMapper,
                            TraceCodeMapper traceCodeMapper, TraceTimelineMapper timelineMapper,
                            PlotMapper plotMapper, UserMapper userMapper,
                            NotificationWriter notificationWriter,
                            NaturalKeyGenerator generator, StateMachine stateMachine) {
        super(mapper);
        this.mapper = mapper;
        this.batchMapper = batchMapper;
        this.traceCodeMapper = traceCodeMapper;
        this.timelineMapper = timelineMapper;
        this.plotMapper = plotMapper;
        this.userMapper = userMapper;
        this.notificationWriter = notificationWriter;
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

            if (batch != null) {
                notifyFarmers(recall, batch);
            }
        }
        return ApiResult.ok(recall);
    }

    /**
     * 召回站内通知：接收人优先取批次 {@code farmerId}，为空时按地块编码反查农户范围。
     * 找不到接收人不报错（召回本身仍然成功）；等级 一级 → 紧急、二级 → 重要。
     */
    private void notifyFarmers(Recall recall, Batch batch) {
        List<String> accounts = recipientAccounts(batch);
        if (accounts.isEmpty()) {
            return;
        }
        String level = "一级".equals(recall.getLevel()) ? "紧急" : "重要";
        String body = "召回单号 " + recall.getNo()
                + "｜等级 " + recall.getLevel()
                + "｜作物 " + recall.getCrop()
                + "｜原因 " + recall.getReason()
                + "｜受影响 " + (recall.getAffected() == null ? 0 : recall.getAffected())
                + "。请立即停止销售并配合回收。";
        for (String account : accounts) {
            notificationWriter.send(account, "召回", level,
                    "产品召回通知：" + batch.getBatchNo(), body);
        }
    }

    private List<String> recipientAccounts(Batch batch) {
        LinkedHashSet<String> accounts = new LinkedHashSet<>();
        if (batch == null) {
            return new ArrayList<>(accounts);
        }
        User farmer = batch.getFarmerId() == null ? null : userMapper.selectById(batch.getFarmerId());
        if (farmer != null && "启用".equals(farmer.getStatus()) && farmer.getAccount() != null) {
            accounts.add(farmer.getAccount());
        }
        if (!accounts.isEmpty() || batch.getPlotId() == null) {
            return new ArrayList<>(accounts);
        }
        Plot plot = plotMapper.selectById(batch.getPlotId());
        String code = plot == null ? null : plot.getCode();
        if (code == null || code.isBlank()) {
            return new ArrayList<>(accounts);
        }
        List<User> farmers = userMapper.selectList(new LambdaQueryWrapper<User>()
                .eq(User::getPortal, PORTAL_APP).eq(User::getStatus, "启用"));
        for (User user : farmers) {
            if (inPlotScope(user.getPlotScope(), code)) {
                accounts.add(user.getAccount());
            }
        }
        return new ArrayList<>(accounts);
    }

    private static boolean inPlotScope(String scope, String code) {
        if (scope == null || scope.isBlank()) {
            return false;
        }
        if (scope.contains("全部")) {
            return true;
        }
        for (String part : scope.split("[、,，;；\\s]+")) {
            if (code.equals(part.trim())) {
                return true;
            }
        }
        return false;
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
