package com.example.trade.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一返回体。code 与 HTTP 状态码保持一致（成功为 0）。
 * 业务失败请用 throw new BusinessException，由 GlobalExceptionHandler 决定状态码，
 * 不要在 Controller 里直接 return Result.error（那样 HTTP 是 200）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {
    private Integer code;
    private String message;
    private T data;

    public static <E> Result<E> success(E data) {
        return new Result<>(0, "操作成功", data);
    }

    public static <E> Result<E> success() {
        return new Result<>(0, "操作成功", null);
    }

    /** 仅异常处理器内部使用 */
    public static <E> Result<E> error(Integer code, String message) {
        return new Result<>(code, message, null);
    }
}
