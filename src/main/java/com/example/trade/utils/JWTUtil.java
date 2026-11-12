package com.example.trade.utils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * JWT 签发与验签。
 *
 * 做成 Spring Bean 而不是静态工具类，是为了让签名密钥走配置（jwt.secret / JWT_SECRET），
 * 不再硬编码在源码里。生产部署时设置环境变量 JWT_SECRET 即可覆盖。
 */
@Component
public class JWTUtil {

    private static final long EXPIRE_MILLIS = 1000L * 60 * 60;

    private final String key;

    public JWTUtil(@Value("${jwt.secret}") String key) {
        this.key = key;
    }

    public String genToken(Map<String, Object> claims) {
        return JWT.create()
                .withClaim("claims", claims)
                .withExpiresAt(new Date(System.currentTimeMillis() + EXPIRE_MILLIS))
                .sign(Algorithm.HMAC256(key));
    }

    /** 密钥不对 / 过期 / 被篡改都会抛 JWTVerificationException，由拦截器转 401 */
    public Map<String, Object> parseToken(String token) {
        DecodedJWT jwt = JWT.require(Algorithm.HMAC256(key)).build().verify(token);
        Map<String, Object> claims = jwt.getClaim("claims").asMap();
        return claims == null ? new HashMap<>() : claims;
    }
}
