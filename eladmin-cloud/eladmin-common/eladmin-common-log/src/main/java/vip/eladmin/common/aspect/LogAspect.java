package vip.eladmin.common.aspect;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import vip.eladmin.common.annotation.Log;
import vip.eladmin.common.api.LogEventDispatcher;
import vip.eladmin.common.model.LogRecordEvent;
import vip.eladmin.common.utils.JsonUtils;
import vip.eladmin.common.utils.RequestHolder;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.common.utils.ThrowableUtil;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 操作日志 AOP 切面：主线程脱敏提取后，通过 {@link LogEventDispatcher} 本地落库或跨服务异步上报
 */
@Slf4j
@Aspect
public class LogAspect {

    /**
     * 定义精确匹配的敏感字段集合（统一转小写并移除下划线/连字符后匹配）
     */
    private static final Set<String> SENSITIVE_KEYS = new HashSet<>(Arrays.asList(
            "password", "pwd", "pass", "oldpass", "newpass",
            "privatekey", "secretkey", "accesskey", "token", "jdbcurl",
            "configvalue"
    ));

    /**
     * 定义词根包含匹配的敏感字段关键词（覆盖 initPassword、appSecret、refreshToken、private_key 等扩展字段）
     */
    private static final List<String> SENSITIVE_KEY_KEYWORDS = Arrays.asList(
            "password", "secret", "token", "privatekey", "accesskey", "credential", "jdbcurl"
    );

    /**
     * 非凭据状态/元数据后缀（避免误脱敏 privateKeyConfigured、tokenExpireTime 等非敏感字段）
     */
    private static final List<String> NON_SENSITIVE_SUFFIXES = Arrays.asList(
            "configured", "enabled", "expired", "time", "date", "count", "length"
    );

    private final ObjectProvider<LogEventDispatcher> dispatcherProvider;
    private final ApplicationEventPublisher eventPublisher;

    public LogAspect(ObjectProvider<LogEventDispatcher> dispatcherProvider,
                     ApplicationEventPublisher eventPublisher) {
        this.dispatcherProvider = dispatcherProvider;
        this.eventPublisher = eventPublisher;
    }

    @Pointcut("@annotation(vip.eladmin.common.annotation.Log)")
    public void logPointcut() {
    }

    @Around("logPointcut()")
    public Object logAround(ProceedingJoinPoint joinPoint) throws Throwable {
        long startTime = System.currentTimeMillis();
        try {
            Object result = joinPoint.proceed();
            publishLog(joinPoint, "INFO", System.currentTimeMillis() - startTime, null);
            return result;
        } catch (Throwable e) {
            publishLog(joinPoint, "ERROR", System.currentTimeMillis() - startTime, ThrowableUtil.getStackTrace(e));
            throw e;
        }
    }

    private void publishLog(ProceedingJoinPoint joinPoint, String logType, long costTime, String exceptionDetail) {
        try {
            HttpServletRequest request = null;
            try {
                request = RequestHolder.getHttpServletRequest();
            } catch (Exception ignored) {
            }
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            Method method = signature.getMethod();
            Log aopLog = method.getAnnotation(Log.class);

            String methodName = joinPoint.getTarget().getClass().getName() + "." + signature.getName() + "()";
            ObjectNode params = getParameter(method, joinPoint.getArgs());

            String username = getUsername();
            if (StringUtils.isBlank(username)) {
                JsonNode usernameNode = params.get("username");
                if (usernameNode != null && usernameNode.isString()) {
                    username = usernameNode.asString();
                }
            }

            LogRecordEvent event = LogRecordEvent.builder()
                    .logType(logType)
                    .time(costTime)
                    .method(methodName)
                    .params(JsonUtils.toJson(params))
                    .description(aopLog != null ? aopLog.value() : "")
                    .username(username)
                    .requestIp(StringUtils.getIp(request))
                    .browser(StringUtils.getBrowser(request))
                    .exceptionDetail(exceptionDetail)
                    .build();
            LogEventDispatcher dispatcher = dispatcherProvider.getIfAvailable();
            if (dispatcher != null) {
                dispatcher.dispatch(event);
            } else {
                eventPublisher.publishEvent(event);
            }
        } catch (Exception ex) {
            log.warn("记录操作日志失败: {}", ex.getMessage());
        }
    }

    static ObjectNode getParameter(Method method, Object[] args) {
        Log aopLog = method.getAnnotation(Log.class);
        if (aopLog != null && !aopLog.saveParams()) {
            return JsonUtils.createObjectNode();
        }
        ObjectNode params = JsonUtils.createObjectNode();
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if (args[i] instanceof MultipartFile
                    || args[i] instanceof HttpServletResponse
                    || args[i] instanceof HttpServletRequest) {
                continue;
            }
            RequestBody requestBody = parameters[i].getAnnotation(RequestBody.class);
            if (requestBody != null) {
                JsonNode json = JsonUtils.valueToTree(args[i]);
                if (json instanceof ArrayNode) {
                    params.set("reqBodyList", json);
                } else if (json instanceof ObjectNode objectNode) {
                    params.setAll(objectNode);
                } else if (json != null && !json.isNull()) {
                    params.set(resolveParamName(parameters[i]), json);
                }
            } else {
                params.set(resolveParamName(parameters[i]), JsonUtils.valueToTree(args[i]));
            }
        }
        maskSensitiveFields(params, resolveExtraSensitiveKeys(aopLog));
        return params;
    }

    static void maskSensitiveFields(JsonNode node) {
        maskSensitiveFields(node, Collections.emptySet());
    }

    private static void maskSensitiveFields(JsonNode node, Set<String> extraSensitiveKeys) {
        if (node instanceof ObjectNode obj) {
            for (String key : new ArrayList<>(obj.propertyNames())) {
                if (isSensitiveKey(key, extraSensitiveKeys)) {
                    obj.put(key, "******");
                } else {
                    maskSensitiveFields(obj.get(key), extraSensitiveKeys);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (JsonNode item : array) {
                maskSensitiveFields(item, extraSensitiveKeys);
            }
        }
    }

    private static boolean isSensitiveKey(String key, Set<String> extraSensitiveKeys) {
        if (key == null) {
            return false;
        }
        String normalized = normalizeKey(key);
        if (normalized.isEmpty()) {
            return false;
        }
        if (SENSITIVE_KEYS.contains(normalized) || extraSensitiveKeys.contains(normalized)) {
            return true;
        }
        for (String suffix : NON_SENSITIVE_SUFFIXES) {
            if (normalized.endsWith(suffix)) {
                return false;
            }
        }
        for (String keyword : SENSITIVE_KEY_KEYWORDS) {
            if (normalized.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> resolveExtraSensitiveKeys(Log aopLog) {
        if (aopLog == null || aopLog.excludeParams().length == 0) {
            return Collections.emptySet();
        }
        Set<String> keys = new HashSet<>();
        for (String param : aopLog.excludeParams()) {
            if (StringUtils.isNotBlank(param)) {
                String normalized = normalizeKey(param.trim());
                if (!normalized.isEmpty()) {
                    keys.add(normalized);
                }
            }
        }
        return keys;
    }

    private static String normalizeKey(String key) {
        return key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
    }

    private static String resolveParamName(Parameter parameter) {
        PathVariable pathVariable = parameter.getAnnotation(PathVariable.class);
        if (pathVariable != null) {
            if (StringUtils.isNotBlank(pathVariable.value())) {
                return pathVariable.value();
            }
            if (StringUtils.isNotBlank(pathVariable.name())) {
                return pathVariable.name();
            }
        }
        RequestParam requestParam = parameter.getAnnotation(RequestParam.class);
        if (requestParam != null) {
            if (StringUtils.isNotBlank(requestParam.value())) {
                return requestParam.value();
            }
            if (StringUtils.isNotBlank(requestParam.name())) {
                return requestParam.name();
            }
        }
        return parameter.getName();
    }

    private String getUsername() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.isAuthenticated()
                    && !(authentication instanceof AnonymousAuthenticationToken)) {
                return authentication.getName();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
