package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Device;
import com.joel.iaimpbackend.entity.DeviceControlLog;
import com.joel.iaimpbackend.mapper.DeviceControlLogMapper;
import com.joel.iaimpbackend.mapper.DeviceMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 农户端设备启停留痕。
 *
 * <p>不开放 {@code /control/**}：服务端校验设备所属地块在本人 plotScope 内，
 * operator 取当前登录用户，避免农户伪造操作人或控制他人设备。
 */
@RestController
@RequestMapping("/api/v1/farmer/device-controls")
@Tag(name = "农户设备控制")
public class FarmerDeviceControlController {

    private static final Set<String> ACTIONS = Set.of("启动", "停止");

    private final DeviceMapper deviceMapper;
    private final DeviceControlLogMapper logMapper;
    private final DataScopeService dataScope;

    public FarmerDeviceControlController(DeviceMapper deviceMapper,
                                         DeviceControlLogMapper logMapper,
                                         DataScopeService dataScope) {
        this.deviceMapper = deviceMapper;
        this.logMapper = logMapper;
        this.dataScope = dataScope;
    }

    public record ControlRequest(Long deviceId, String action) {}

    @PostMapping
    @Operation(summary = "下发启停指令（仅记录受理）")
    public ApiResult<DeviceControlLog> control(@RequestBody ControlRequest request) {
        CurrentUser.User user = CurrentUser.get();
        if (user == null) {
            throw ApiException.unauthorized("未登录");
        }
        if (request == null || request.deviceId() == null) {
            throw ApiException.badRequest("缺少设备编号");
        }
        String action = request.action() == null ? "" : request.action().trim();
        if (!ACTIONS.contains(action)) {
            throw ApiException.badRequest("action 仅支持 启动/停止");
        }
        Device device = deviceMapper.selectById(request.deviceId());
        if (device == null) {
            throw ApiException.notFound("设备不存在");
        }
        dataScope.assertPlotAllowed(device.getPlotId());

        DeviceControlLog log = new DeviceControlLog();
        log.setDeviceId(device.getId());
        log.setAction(action);
        log.setResult("成功");
        log.setOperator(user.name());
        log.setTime(LocalDateTime.now());
        logMapper.insert(log);
        return ApiResult.ok(log);
    }
}
