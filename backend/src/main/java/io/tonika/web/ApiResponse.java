package io.tonika.web;

/**
 * 全站统一响应体。code == 0 表示成功。
 * 前端 api/client.ts 按这个约定判断成功与否，改这里必须同步改前端。
 */
public record ApiResponse<T>(int code, String message, T data) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "ok", data);
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}