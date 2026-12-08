package com.joel.iaimpbackend.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Device;
import com.joel.iaimpbackend.entity.DeviceCommand;
import com.joel.iaimpbackend.entity.DeviceControlLog;
import com.joel.iaimpbackend.mapper.DeviceCommandMapper;
import com.joel.iaimpbackend.mapper.DeviceControlLogMapper;
import com.joel.iaimpbackend.mapper.DeviceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 设备命令生命周期：创建 → 下发 → 回执 / 超时。
 *
 * <p>约定：
 * <ul>
 *   <li>只允许控制 {@code 灌溉} / {@code 控制器} 类型设备；农户按 {@code plotScope} 校验与分页。</li>
 *   <li>下发失败不等于接口失败：仍返回 200，命令状态置「失败」并带 {@code resultMessage}。</li>
 *   <li>终态（成功/失败/超时）才补写一条 {@code deviceControlLogs}（超时记为失败）。</li>
 *   <li>不更新 {@code devices.status/lastSeen}（在线语义由设备管理负责）。</li>
 *   <li>单实例假设：不做重发 / 去重表，回执幂等依赖状态机与乐观锁。</li>
 * </ul>
 */
@Service
public class DeviceCommandService {

    private static final Logger log = LoggerFactory.getLogger(DeviceCommandService.class);

    public static final Set<String> CONTROLLABLE_TYPES = Set.of("灌溉", "控制器");
    public static final Set<String> ACTIONS = Set.of("启动", "停止");
    public static final Set<String> ACK_RESULTS = Set.of("成功", "失败");

    private static final int MAX_MESSAGE_LENGTH = 255;
    private static final long MAX_PAGE_SIZE = 100;

    private final DeviceCommandMapper commandMapper;
    private final DeviceControlLogMapper logMapper;
    private final DeviceMapper deviceMapper;
    private final DataScopeService dataScope;
    private final NaturalKeyGenerator generator;
    private final DeviceCommandDispatcher dispatcher;
    private final ApplicationEventPublisher publisher;

    @Value("${app.command.timeout-ms:60000}")
    private long timeoutMs = 60000;

    public DeviceCommandService(DeviceCommandMapper commandMapper, DeviceControlLogMapper logMapper,
                                DeviceMapper deviceMapper, DataScopeService dataScope,
                                NaturalKeyGenerator generator, DeviceCommandDispatcher dispatcher,
                                ApplicationEventPublisher publisher) {
        this.commandMapper = commandMapper;
        this.logMapper = logMapper;
        this.deviceMapper = deviceMapper;
        this.dataScope = dataScope;
        this.generator = generator;
        this.dispatcher = dispatcher;
        this.publisher = publisher;
    }

    /**
     * 创建并尝试下发一条启停命令。HTTP 层始终 200：下发失败体现在返回行的状态与原因里。
     */
    public DeviceCommand create(Long deviceId, String action) {
        if (deviceId == null) {
            throw ApiException.badRequest("缺少设备编号");
        }
        String normalizedAction = action == null ? "" : action.trim();
        if (!ACTIONS.contains(normalizedAction)) {
            throw ApiException.badRequest("action 仅支持 启动/停止");
        }
        Device device = deviceMapper.selectById(deviceId);
        if (device == null) {
            throw ApiException.notFound("设备不存在");
        }
        if (!CONTROLLABLE_TYPES.contains(device.getType())) {
            throw ApiException.badRequest("设备类型「" + device.getType() + "」不支持远程启停，仅限 灌溉/控制器");
        }
        dataScope.assertPlotAllowed(device.getPlotId());

        CurrentUser.User user = CurrentUser.get();
        LocalDateTime now = LocalDateTime.now();
        DeviceCommand command = new DeviceCommand();
        command.setNo(generator.next("deviceCommands.no", "deviceCommands", "no", "CMD-", 4, true));
        command.setDeviceId(device.getId());
        command.setPlotId(device.getPlotId());
        command.setAction(normalizedAction);
        command.setStatus("待下发");
        command.setOperator(user == null ? null : user.name());
        command.setRequestedAt(now);
        command.setVersion(0);
        commandMapper.insert(command);

        if (dispatcher.dispatch(command)) {
            command.setStatus("已下发");
            command.setDispatchedAt(LocalDateTime.now());
            commandMapper.updateById(command);
            publisher.publishEvent(new DeviceCommandDispatchedEvent(
                    command.getId(), command.getNo(), command.getDeviceId(), command.getAction()));
        } else {
            command.setStatus("失败");
            command.setFinishedAt(LocalDateTime.now());
            command.setResultMessage("MQTT 未启用或 broker 未连接，指令未下发");
            commandMapper.updateById(command);
            writeTerminalLog(command);
        }
        return command;
    }

    /**
     * 分页列表：农户按 {@code plotScope} 过滤，其它门户不过滤。
     */
    public PageResult<DeviceCommand> page(long page, long size, Long deviceId) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            Page<DeviceCommand> empty = new Page<>(current, pageSize);
            empty.setRecords(List.of());
            empty.setTotal(0);
            return PageResult.of(empty);
        }
        LambdaQueryWrapper<DeviceCommand> wrapper = new LambdaQueryWrapper<>();
        if (deviceId != null) {
            wrapper.eq(DeviceCommand::getDeviceId, deviceId);
        }
        if (scope != null) {
            wrapper.in(DeviceCommand::getPlotId, scope);
        }
        wrapper.orderByDesc(DeviceCommand::getRequestedAt).orderByDesc(DeviceCommand::getId);
        IPage<DeviceCommand> result = commandMapper.selectPage(new Page<>(current, pageSize), wrapper);
        return PageResult.of(result);
    }

    /** 详情：农户只能看本人地块范围内的命令 */
    public DeviceCommand get(Long id) {
        DeviceCommand command = commandMapper.selectById(id);
        if (command == null) {
            throw ApiException.notFound("命令不存在");
        }
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && !scope.contains(command.getPlotId())) {
            throw ApiException.forbidden("无权访问该命令");
        }
        return command;
    }

    /**
     * 处理设备回执：仅允许「已下发 → 成功/失败」；未知命令 / 重复回执 / 非法结果一律忽略。
     */
    @Transactional
    public Optional<DeviceCommand> ack(Long commandId, String result, String message) {
        if (commandId == null) {
            log.warn("设备回执缺少 commandId，已忽略");
            return Optional.empty();
        }
        DeviceCommand command = commandMapper.selectById(commandId);
        if (command == null) {
            log.warn("设备回执指向未知命令 id={}，已忽略", commandId);
            return Optional.empty();
        }
        String target = result == null ? "" : result.trim();
        if (!ACK_RESULTS.contains(target)) {
            log.warn("设备回执结果非法 commandId={} result={}，已忽略", commandId, result);
            return Optional.empty();
        }
        if (!"已下发".equals(command.getStatus())) {
            log.warn("命令 {} 当前状态为「{}」，回执（{}）已忽略", commandId, command.getStatus(), target);
            return Optional.empty();
        }
        command.setStatus(target);
        command.setFinishedAt(LocalDateTime.now());
        command.setResultMessage(truncate(message));
        if (commandMapper.updateById(command) == 0) {
            return Optional.empty();
        }
        writeTerminalLog(command);
        return Optional.of(command);
    }

    /**
     * 超时兜底：把「已下发」且超过 {@code app.command.timeout-ms} 未回执的命令置「超时」，并补写失败日志。
     *
     * @return 本轮置为超时的命令条数
     */
    @Transactional
    public int timeoutOnce() {
        long window = timeoutMs <= 0 ? 60000 : timeoutMs;
        LocalDateTime deadline = LocalDateTime.now().minus(Duration.ofMillis(window));
        List<DeviceCommand> stale = commandMapper.selectList(
                new LambdaQueryWrapper<DeviceCommand>()
                        .eq(DeviceCommand::getStatus, "已下发")
                        .lt(DeviceCommand::getDispatchedAt, deadline));
        int count = 0;
        for (DeviceCommand command : stale) {
            command.setStatus("超时");
            command.setFinishedAt(LocalDateTime.now());
            command.setResultMessage("等待设备回执超时（" + (window / 1000) + " 秒）");
            if (commandMapper.updateById(command) > 0) {
                writeTerminalLog(command);
                count++;
            }
        }
        if (count > 0) {
            log.info("设备命令超时扫描：{} 条置为超时", count);
        }
        return count;
    }

    private void writeTerminalLog(DeviceCommand command) {
        DeviceControlLog log = new DeviceControlLog();
        log.setDeviceId(command.getDeviceId());
        log.setAction(command.getAction());
        log.setResult("成功".equals(command.getStatus()) ? "成功" : "失败");
        log.setOperator(command.getOperator());
        log.setTime(LocalDateTime.now());
        logMapper.insert(log);
    }

    private String truncate(String message) {
        if (message == null) {
            return null;
        }
        String trimmed = message.trim();
        return trimmed.length() > MAX_MESSAGE_LENGTH ? trimmed.substring(0, MAX_MESSAGE_LENGTH) : trimmed;
    }
}
