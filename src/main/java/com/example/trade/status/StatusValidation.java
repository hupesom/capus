package com.example.trade.status;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * status 取值校验器。
 *
 * null 视为合法：这个注解只约束「传了值时的取值范围」，是否必填交给 @NotNull。
 * 否则发布商品 / 下单时客户端不传 status 会被误判成非法值，
 * 而 status 本来就由服务端赋值（商品 add 固定 1、订单 add 固定 1）。
 */
public class StatusValidation implements ConstraintValidator<Status, Integer> {

    private int[] values;

    @Override
    public void initialize(Status constraintAnnotation) {
        this.values = constraintAnnotation.values();
    }

    @Override
    public boolean isValid(Integer s, ConstraintValidatorContext constraintValidatorContext) {
        if (s == null) {
            return true;
        }
        for (int value : values) {
            if (value == s) {
                return true;
            }
        }
        return false;
    }
}
