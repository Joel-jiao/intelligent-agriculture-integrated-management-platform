package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.security.RolePermissions;
import com.joel.iaimpbackend.entity.Role;
import com.joel.iaimpbackend.entity.RolePermission;
import com.joel.iaimpbackend.mapper.RoleMapper;
import com.joel.iaimpbackend.mapper.RolePermissionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/system/roles")
@Tag(name = "角色")
public class RoleController extends BaseCrudController<Role> {

    private final RoleMapper mapper;
    private final RolePermissionMapper permissionMapper;
    private final RolePermissions rolePermissions;

    public RoleController(RoleMapper mapper, RolePermissionMapper permissionMapper,
                          RolePermissions rolePermissions) {
        super(mapper);
        this.mapper = mapper;
        this.permissionMapper = permissionMapper;
        this.rolePermissions = rolePermissions;
    }

    @PostMapping
    @Operation(summary = "新增角色")
    public ApiResult<Role> create(@RequestBody Role role) {
        mapper.insert(role);
        return ApiResult.ok(role);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新角色")
    public ApiResult<Role> update(@PathVariable Long id, @RequestBody Role role) {
        role.setId(id);
        if (mapper.updateById(role) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }

    @GetMapping("/{id}/permissions")
    @Operation(summary = "查询角色权限")
    public ApiResult<List<RolePermission>> permissions(@PathVariable Long id) {
        return ApiResult.ok(permissionMapper.selectList(
                new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, id)));
    }

    @PutMapping("/{id}/permissions")
    @Operation(summary = "设置角色权限", description = "整表覆盖该角色的权限明细")
    @Transactional
    public ApiResult<Void> setPermissions(@PathVariable Long id, @RequestBody List<String> permissions) {
        permissionMapper.delete(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, id));
        for (String permission : permissions) {
            if (permission == null || permission.isBlank()) {
                continue;
            }
            RolePermission rp = new RolePermission();
            rp.setRoleId(id);
            rp.setPermission(permission);
            permissionMapper.insert(rp);
        }
        rolePermissions.invalidate();
        return ApiResult.ok();
    }
}
