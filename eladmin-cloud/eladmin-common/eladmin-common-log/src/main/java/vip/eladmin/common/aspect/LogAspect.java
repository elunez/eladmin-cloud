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
import org.springframework.web.bind.annotation.RequestBody;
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
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 操作日志 AOP 切面：主线程脱敏提取后，通过 {@link LogEventDispatcher} 本地落库或跨服务异步上报
 */
@Slf4j
@Aspect
public class LogAspect {

    private static final Set<String> SENSITIVE_KEYS = new HashSet<>(Arrays.asList(
            "password", "pwd", "pass", "oldpass", "newpass",
            "privatekey", "secretkey", "accesskey", "token", "jdbcurl"
    ));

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

    private static ObjectNode getParameter(Method method, Object[] args) {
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
                    params.set(parameters[i].getName(), json);
                }
            } else {
                params.set(parameters[i].getName(), JsonUtils.valueToTree(args[i]));
            }
        }
        maskSensitiveFields(params);
        return params;
    }

    private static void maskSensitiveFields(JsonNode node) {
        if (node instanceof ObjectNode obj) {
            for (String key : new ArrayList<>(obj.propertyNames())) {
                if (key != null && SENSITIVE_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                    obj.put(key, "******");
                } else {
                    maskSensitiveFields(obj.get(key));
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (JsonNode item : array) {
                maskSensitiveFields(item);
            }
        }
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
