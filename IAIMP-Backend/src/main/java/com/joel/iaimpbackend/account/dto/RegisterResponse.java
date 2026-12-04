package com.joel.iaimpbackend.account.dto;

/**
 * 注册成功返回体：只回执身份信息，不直接签发令牌，注册后仍走统一登录入口。
 */
public record RegisterResponse(String account, String name, String portal) {}
