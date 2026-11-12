package com.example.trade.conf;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ObjectMapper 配置。
 *
 * ⚠️ 为什么必须自己配，不能删掉这个类：
 *   Spring Boot 4 把 Jackson 的自动配置拆到了 spring-boot-jackson 模块，
 *   而本项目 pom 里没有引那个模块（只有 jackson-databind），
 *   所以 Spring 不会自动注册 ObjectMapper —— 必须自己 @Bean。
 *
 * ⚠️ 为什么必须 registerModule(new JavaTimeModule())：
 *   jackson-databind 本身不认识 LocalDateTime。
 *   不注册模块的话，Goods 序列化会直接抛：
 *   InvalidDefinitionException: Java 8 date/time type
 *   `java.time.LocalDateTime` not supported by default
 *   （Goods 实体里有 createTime / updateTime 两个 LocalDateTime 字段）
 *
 * ⚠️ 为什么必须 disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)：
 *   不加的话 LocalDateTime 会变成数字时间戳（1754887200000），
 *   前端拿到的是数字，不是 "2026-11-12 10:30:00" 这样的字符串。
 *
 * @author hupesom
 * @create 2026-10-28 14:14
 */
@Configuration
public class JacksonConfig {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}
