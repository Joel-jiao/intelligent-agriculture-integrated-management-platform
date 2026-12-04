package com.joel.iaimpbackend.account.dto;

/**
 * 注册请求体。
 *
 * <p>{@code role} 可为中文角色名（如「农户」「园区管理员」）或角色编码（如 {@code FARMER}），
 * 留空按农户处理。安全约束：匿名只能注册农户；非农户角色必须携带拥有 {@code users}
 * 权限的令牌（运维端账号），否则 403。客户端不能通过该字段绕过服务端校验。
 */
public record RegisterRequest(String account, String password, String name, String phone, String role) {}
