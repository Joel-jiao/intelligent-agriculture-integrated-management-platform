package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Device;
import com.joel.iaimpbackend.mapper.DeviceMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@RequestMapping("/api/v1/iot/devices")
@Tag(name = "设备")
public class DeviceController extends BaseCrudController<Device> {

    private final DeviceMapper mapper;
    private final NaturalKeyGenerator generator;
    private final DataScopeService dataScope;

    public DeviceController(DeviceMapper mapper, NaturalKeyGenerator generator, DataScopeService dataScope) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
        this.dataScope = dataScope;
    }

    /** 农户只看本人地块下的设备 */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<Device>> page(@RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<Device> wrapper = new LambdaQueryWrapper<>();
        if (scope != null) {
            wrapper.in(Device::getPlotId, scope);
        }
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(Device device) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(device.getPlotId());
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
