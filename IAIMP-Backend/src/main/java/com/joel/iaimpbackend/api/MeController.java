package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.support.SessionTimeout;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/system/me")
@Tag(name = "本人资料")
public class MeController {

    private final UserMapper mapper;

    public MeController(UserMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "查询本人资料")
    public ApiResult<User> get() {
        return ApiResult.ok(currentUser());
    }

    @PatchMapping
    @Operation(summary = "更新本人资料",
            description = "仅允许修改 name/phone/email/department/position/office/dutyPhone/bio、"
                    + "监管字段 unit/jurisdiction/address/remark（字符串，长度 ≤128/128/255/500）、"
                    + "通知偏好 notifySms/notifyWeekly/notifyAlarm（布尔值）"
                    + "与会话超时 sessionTimeout（5~43200 的整数分钟，下次登录生效）")
    public ApiResult<User> update(@RequestBody Map<String, Object> body) {
        User user = currentUser();
        LambdaUpdateWrapper<User> update = new LambdaUpdateWrapper<User>().eq(User::getId, user.getId());
        if (body.containsKey("name")) user.setName(str(body.get("name")));
        if (body.containsKey("phone")) user.setPhone(str(body.get("phone")));
        if (body.containsKey("email")) user.setEmail(str(body.get("email")));
        if (body.containsKey("department")) user.setDepartment(str(body.get("department")));
        if (body.containsKey("position")) user.setPosition(str(body.get("position")));
        if (body.containsKey("office")) user.setOffice(str(body.get("office")));
        if (body.containsKey("dutyPhone")) user.setDutyPhone(str(body.get("dutyPhone")));
        if (body.containsKey("bio")) user.setBio(str(body.get("bio")));
        if (body.containsKey("unit")) {
            String v = strLimited(body.get("unit"), "unit", 128);
            if (v == null) update.set(User::getUnit, null); else user.setUnit(v);
        }
        if (body.containsKey("jurisdiction")) {
            String v = strLimited(body.get("jurisdiction"), "jurisdiction", 128);
            if (v == null) update.set(User::getJurisdiction, null); else user.setJurisdiction(v);
        }
        if (body.containsKey("address")) {
            String v = strLimited(body.get("address"), "address", 255);
            if (v == null) update.set(User::getAddress, null); else user.setAddress(v);
        }
        if (body.containsKey("remark")) {
            String v = strLimited(body.get("remark"), "remark", 500);
            if (v == null) update.set(User::getRemark, null); else user.setRemark(v);
        }
        if (body.containsKey("notifySms")) user.setNotifySms(bool(body.get("notifySms"), "notifySms"));
        if (body.containsKey("notifyWeekly")) user.setNotifyWeekly(bool(body.get("notifyWeekly"), "notifyWeekly"));
        if (body.containsKey("notifyAlarm")) user.setNotifyAlarm(bool(body.get("notifyAlarm"), "notifyAlarm"));
        if (body.containsKey("sessionTimeout")) {
            user.setSessionTimeout(SessionTimeout.validate(body.get("sessionTimeout"), "sessionTimeout"));
        }
        mapper.update(user, update);
        return ApiResult.ok(mapper.selectById(user.getId()));
    }

    private User currentUser() {
        CurrentUser.User current = CurrentUser.get();
        if (current == null) {
            throw ApiException.unauthorized("未登录");
        }
        User user = mapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getAccount, current.account()));
        if (user == null) {
            throw ApiException.notFound("账号不存在");
        }
        return user;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /** 监管端专属字符串字段：只接受 String / null；trim 后空串转 NULL；超长 400（对齐 DDL 长度） */
    private static String strLimited(Object value, String field, int maxLength) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw ApiException.badRequest(field + " 必须是字符串");
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw ApiException.badRequest(field + " 长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    /** 通知偏好只接受 JSON 布尔值；数字 / 字符串 / null 一律 400，避免任意值被写进 TINYINT(1) */
    private static Boolean bool(Object value, String field) {
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw ApiException.badRequest(field + " 必须是布尔值");
    }
}
