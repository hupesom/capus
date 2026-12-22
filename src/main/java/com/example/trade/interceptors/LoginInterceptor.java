package com.example.trade.interceptors;

import com.example.trade.utils.JWTUtil;
import com.example.trade.utils.ThreadLocalUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

/**
 * 登录校验拦截器：校验 Redis 里的有效 token → 解析身份 → 放 ThreadLocal。
 * 免登录规则按「HTTP 方法 + 路径」判断，写操作一律要登录。
 *
 * 免登录的 GET 接口也会「顺手认一下人」：带了有效 token 就放进 ThreadLocal，
 * 没带或 token 失效也照样放行。这样商品详情能按登录用户记浏览 UV，
 * 游客访问又不被拦。
 */
@Component
public class LoginInterceptor implements HandlerInterceptor {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    private static final Set<String> PUBLIC_GET_PATHS = Set.of(
            "/goods", "/goods/detail", "/goods/nearby", "/category",
            "/review/goods", "/review/user", "/spot"
    );

    private static final Set<String> PUBLIC_ALL_PATHS = Set.of(
            "/user/login", "/user/register"
    );

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JWTUtil jwtUtil;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 不存在的路径让 DispatcherServlet 返 404，别误报成 401
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        if (isPublic(request)) {
            // 公开接口：能认出登录用户就认（UV 用），认不出也放行
            trySetUser(request);
            return true;
        }

        String token = request.getHeader(AUTHORIZATION_HEADER);
        if (token == null || token.isBlank()) {
            writeUnauthorized(response, "请先登录");
            return false;
        }
        if (!trySetUser(request)) {
            writeUnauthorized(response, "登录已失效，请重新登录");
            return false;
        }
        return true;
    }

    /** 尝试从 Authorization 解析当前用户并放进 ThreadLocal；无效/没带返回 false，不写响应 */
    private boolean trySetUser(HttpServletRequest request) {
        String token = request.getHeader(AUTHORIZATION_HEADER);
        if (token == null || token.isBlank()) {
            return false;
        }
        if (token.startsWith(BEARER_PREFIX)) {
            token = token.substring(BEARER_PREFIX.length());
        }
        try {
            String redisToken = stringRedisTemplate.opsForValue().get(token);
            if (redisToken == null) {
                return false;
            }
            Map<String, Object> map = jwtUtil.parseToken(redisToken);
            ThreadLocalUtil.set(map);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isPublic(HttpServletRequest request) {
        // 去掉 context-path，部署在非根路径时免登录规则才不会整体失效
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length()) : uri;
        if (PUBLIC_ALL_PATHS.contains(path)) {
            return true;
        }
        boolean isReadMethod = "GET".equalsIgnoreCase(request.getMethod())
                || "HEAD".equalsIgnoreCase(request.getMethod());
        return isReadMethod && PUBLIC_GET_PATHS.contains(path);
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws Exception {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String json = "{\"code\":401,\"message\":\"" + message + "\",\"data\":null}";
        response.getWriter().write(json);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                @Nullable Exception ex) throws Exception {
        ThreadLocalUtil.remove();
    }
}
