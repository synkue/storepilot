package com.storepilot.common.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 标注在 Service/Controller 方法上，自动记录操作审计日志（不记录请求体中的密码等敏感字段） */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audit {
    String module();
    String action();
}
