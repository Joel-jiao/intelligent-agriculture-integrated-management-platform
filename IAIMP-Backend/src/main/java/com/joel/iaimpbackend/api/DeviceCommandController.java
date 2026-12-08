package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.entity.DeviceCommand;
import com.joel.iaimpbackend.support.DeviceCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端设备命令：创建即尝试 MQTT 下发，回执 / 超时由后台链路推进状态。
 */
@RestController
@RequestMapping("/api/v1/control/device-commands")
@Tag(name = "设备命令")
public class DeviceCommandController {

    private final DeviceCommandService service;

    public DeviceCommandController(DeviceCommandService service) {
        this.service = service;
    }

    public record CommandRequest(Long deviceId, String action) {}

    @PostMapping
    @Operation(summary = "创建并下发启停命令（下发失败仍返回 200，status=失败）")
    public ApiResult<DeviceCommand> create(@RequestBody CommandRequest request) {
        return ApiResult.ok(service.create(
                request == null ? null : request.deviceId(),
                request == null ? null : request.action()));
    }

    @GetMapping
    @Operation(summary = "命令分页列表")
    public ApiResult<PageResult<DeviceCommand>> page(@RequestParam(defaultValue = "1") long page,
                                                     @RequestParam(defaultValue = "10") long size,
                                                     @RequestParam(required = false) Long deviceId) {
        return ApiResult.ok(service.page(page, size, deviceId));
    }

    @GetMapping("/{id}")
    @Operation(summary = "命令详情")
    public ApiResult<DeviceCommand> get(@PathVariable Long id) {
        return ApiResult.ok(service.get(id));
    }
}
