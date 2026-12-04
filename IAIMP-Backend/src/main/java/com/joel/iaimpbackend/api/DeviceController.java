package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Device;
import com.joel.iaimpbackend.mapper.DeviceMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/iot/devices")
@Tag(name = "设备")
public class DeviceController extends BaseCrudController<Device> {

    private final DeviceMapper mapper;    private final NaturalKeyGenerator generator;

    public DeviceController(DeviceMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增设备")
    public ApiResult<Device> create(@RequestBody Device entity) {
        entity.setNo(generator.next("devices.no", "devices", "no", "DEV-", 3, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新设备")
    public ApiResult<Device> update(@PathVariable Long id, @RequestBody Device entity) {
        entity.setId(id);
        assertUpdated(mapper.updateById(entity), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}