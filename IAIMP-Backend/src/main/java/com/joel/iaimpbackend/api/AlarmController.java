package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Alarm;
import com.joel.iaimpbackend.mapper.AlarmMapper;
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
@RequestMapping("/api/v1/alarm/alarms")
@Tag(name = "告警")
public class AlarmController extends BaseCrudController<Alarm> {

    private final AlarmMapper mapper;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;

    public AlarmController(AlarmMapper mapper, NaturalKeyGenerator generator, StateMachine stateMachine) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
        this.stateMachine = stateMachine;
    }

    @PostMapping
    @Operation(summary = "新增告警")
    public ApiResult<Alarm> create(@RequestBody Alarm alarm) {
        alarm.setNo(generator.next("alarms.no", "alarms", "no", "ALM-", 2, true));
        mapper.insert(alarm);
        return ApiResult.ok(alarm);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新告警（状态流转受状态机约束）")
    public ApiResult<Alarm> update(@PathVariable Long id, @RequestBody Alarm alarm) {
        Alarm existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (alarm.getStatus() != null) {
            stateMachine.assertTransition("alarms", existing.getStatus(), alarm.getStatus());
        }
        alarm.setId(id);
        assertUpdated(mapper.updateById(alarm), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
