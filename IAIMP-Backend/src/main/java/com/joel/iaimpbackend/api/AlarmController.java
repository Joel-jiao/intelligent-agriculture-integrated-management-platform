package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Alarm;
import com.joel.iaimpbackend.mapper.AlarmMapper;
import com.joel.iaimpbackend.support.AlarmMessageWriter;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import com.joel.iaimpbackend.support.StateMachine;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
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
@RequestMapping("/api/v1/alarm/alarms")
@Tag(name = "告警")
public class AlarmController extends BaseCrudController<Alarm> {

    private final AlarmMapper mapper;
    private final AlarmMessageWriter messageWriter;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;
    private final DataScopeService dataScope;

    public AlarmController(AlarmMapper mapper, AlarmMessageWriter messageWriter, NaturalKeyGenerator generator,
                           StateMachine stateMachine, DataScopeService dataScope) {
        super(mapper);
        this.mapper = mapper;
        this.messageWriter = messageWriter;
        this.generator = generator;
        this.stateMachine = stateMachine;
        this.dataScope = dataScope;
    }

    /** 农户只看本人地块告警（移动端首页角标） */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<Alarm>> page(@RequestParam(defaultValue = "1") long page,
                                             @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<Alarm> wrapper = new LambdaQueryWrapper<>();
        if (scope != null) {
            wrapper.in(Alarm::getPlotId, scope);
        }
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(Alarm alarm) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(alarm.getPlotId());
    }

    @PostMapping
    @Operation(summary = "新增告警")
    @Transactional
    public ApiResult<Alarm> create(@RequestBody Alarm alarm) {
        alarm.setNo(generator.next("alarms.no", "alarms", "no", "ALM-", 2, true));
        mapper.insert(alarm);
        messageWriter.write(alarm);
        return ApiResult.ok(alarm);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新告警（状态流转受状态机约束）")
    @Transactional
    public ApiResult<Alarm> update(@PathVariable Long id, @RequestBody Alarm alarm) {
        Alarm existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (alarm.getStatus() != null) {
            stateMachine.assertTransition("alarms", existing.getStatus(), alarm.getStatus());
        }
        String previousStatus = existing.getStatus();
        alarm.setId(id);
        assertUpdated(mapper.updateById(alarm), id);
        Alarm saved = mapper.selectById(id);
        if (saved != null && saved.getStatus() != null && !saved.getStatus().equals(previousStatus)) {
            messageWriter.write(saved, previousStatus);
        }
        return ApiResult.ok(saved);
    }
}
