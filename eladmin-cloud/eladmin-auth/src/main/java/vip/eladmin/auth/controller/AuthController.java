package vip.eladmin.auth.controller;

import cn.hutool.core.util.IdUtil;
import com.wf.captcha.base.Captcha;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.auth.config.CaptchaConfig;
import vip.eladmin.auth.config.LoginCodeEnum;
import vip.eladmin.auth.config.LoginProperties;
import vip.eladmin.auth.model.AuthUserReq;
import vip.eladmin.auth.service.AuthLoginSecurityService;
import vip.eladmin.auth.service.AuthSessionService;
import vip.eladmin.common.annotation.rest.AnonymousDeleteMapping;
import vip.eladmin.common.annotation.rest.AnonymousGetMapping;
import vip.eladmin.common.annotation.rest.AnonymousPostMapping;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.config.properties.RsaProperties;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.constant.SysConfigKeys;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.LoginLogEvent;
import vip.eladmin.common.security.UserContextCache;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.RsaUtils;
import vip.eladmin.common.utils.SecurityUtils;
import vip.eladmin.common.utils.StringUtils;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 统一认证授权接口（网关对外路径：/api/auth/**）
 */
@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "认证：系统授权接口")
public class AuthController {

    private static final String INVALID_CREDENTIALS_MESSAGE = "用户名或密码错误";
    private static final String DUMMY_PASSWORD_HASH = new BCryptPasswordEncoder().encode(IdUtil.fastSimpleUUID());

    private final JwtProperties jwtProperties;
    private final JwtTokenHelper jwtTokenHelper;
    private final RedisUtils redisUtils;
    private final CaptchaConfig captchaConfig;
    private final LoginProperties loginProperties;
    private final PasswordEncoder passwordEncoder;
    private final RsaProperties rsaProperties;
    private final ConfigApi configApi;
    private final UserContextCache userContextCache;
    private final AuthLoginSecurityService loginSecurityService;
    private final AuthSessionService authSessionService;
    private final SystemInternalClient systemInternalClient;

    @Operation(summary = "登录授权")
    @AnonymousPostMapping(value = "/login")
    public ResponseEntity<Object> login(@Validated @RequestBody AuthUserReq authUser, HttpServletRequest request) {
        String username = authUser.getUsername() == null ? null : authUser.getUsername().trim();
        String requestIp = StringUtils.getIp(request);
        String sourceIp = StringUtils.getRemoteIp(request);
        String browser = StringUtils.getBrowser(request);
        String os = StringUtils.getOs(request);

        loginSecurityService.checkLoginFailRateLimit(sourceIp);
        String auditFailureMessage = null;
        try {
            loginSecurityService.checkNotLocked(username, sourceIp);
            boolean captchaEnabled = configApi.getBoolean(SysConfigKeys.ACCOUNT_CAPTCHA_ENABLED, true);
            if (captchaEnabled) {
                String captchaKey = authUser.getUuid();
                String codeKeyPrefix = jwtProperties.getCodeKey();
                if (StringUtils.isBlank(captchaKey) || StringUtils.isBlank(codeKeyPrefix)
                        || !captchaKey.startsWith(codeKeyPrefix)
                        || captchaKey.length() <= codeKeyPrefix.length()) {
                    throw new BadRequestException("验证码不存在或已过期");
                }
                String code = redisUtils.get(captchaKey, String.class);
                redisUtils.del(captchaKey);
                if (StringUtils.isBlank(code)) {
                    throw new BadRequestException("验证码不存在或已过期");
                }
                if (StringUtils.isBlank(authUser.getCode()) || !authUser.getCode().equalsIgnoreCase(code)) {
                    throw new BadRequestException("验证码错误");
                }
            }
            if (authUser.getPassword().length() > 4096) {
                throw new BadRequestException("密码长度超出限制");
            }
            String password;
            try {
                password = RsaUtils.decryptByPrivateKey(rsaProperties.getPrivateKey(), authUser.getPassword());
            } catch (Exception e) {
                throw new BadRequestException("密码解密失败，请刷新页面后重试");
            }

            AuthUserDetailDto userDetail = systemInternalClient.getLoginUserDetail(username);
            if (userDetail == null || userDetail.getId() == null) {
                passwordEncoder.matches(password, DUMMY_PASSWORD_HASH);
                String failureNote = loginSecurityService.recordLoginFailure(username, sourceIp);
                auditFailureMessage = "用户不存在（" + failureNote + "）";
                throw new BadRequestException(INVALID_CREDENTIALS_MESSAGE);
            }
            if (!passwordEncoder.matches(password, userDetail.getPassword())) {
                auditFailureMessage = loginSecurityService.recordLoginFailure(username, sourceIp);
                throw new BadRequestException(INVALID_CREDENTIALS_MESSAGE);
            }
            if (!Boolean.TRUE.equals(userDetail.getEnabled())) {
                throw new BadRequestException("账号未激活！");
            }

            username = userDetail.getUsername();
            loginSecurityService.clearLoginFailure(username, sourceIp);

            // 同步写入共享 LoginUser 缓存，供下游微服务零 DB 鉴权
            userContextCache.put(username, userDetail.toLoginUser());

            String token = jwtTokenHelper.createToken(userDetail.getId(), username);
            boolean singleLogin = configApi.getBoolean(SysConfigKeys.ACCOUNT_SINGLE_LOGIN, loginProperties.isSingleLogin());
            authSessionService.saveSession(userDetail, token, request, singleLogin);
            reportLoginLog(username, true, "登录成功", requestIp, browser, os);

            Map<String, Object> authInfo = new HashMap<>(2);
            authInfo.put("token", jwtProperties.getTokenPrefix() + token);
            authInfo.put("user", buildUserInfo(userDetail));
            return ResponseEntity.ok(authInfo);
        } catch (Exception e) {
            if (!isTooManyRequests(e)) {
                loginSecurityService.recordLoginSourceFailure(sourceIp);
            }
            String message = StringUtils.isNotBlank(auditFailureMessage)
                    ? auditFailureMessage
                    : (StringUtils.isNotBlank(e.getMessage()) ? e.getMessage() : "登录失败");
            reportLoginLog(username, false, message, requestIp, browser, os);
            throw e;
        }
    }

    @Operation(summary = "获取当前登录用户信息")
    @GetMapping(value = "/info")
    public ResponseEntity<Map<String, Object>> getUserInfo() {
        String username = SecurityUtils.getCurrentUsername();
        AuthUserDetailDto detail = systemInternalClient.getLoginUserDetail(username);
        if (detail == null || !Boolean.TRUE.equals(detail.getEnabled())) {
            throw new BadRequestException(HttpStatus.UNAUTHORIZED, "当前登录状态过期");
        }
        userContextCache.put(detail.getUsername(), detail.toLoginUser());
        return ResponseEntity.ok(buildUserInfo(detail));
    }

    @Operation(summary = "获取登录图形验证码")
    @AnonymousGetMapping(value = "/code")
    public ResponseEntity<Object> getCode(HttpServletRequest request) {
        loginSecurityService.checkCodeRateLimit(StringUtils.getRemoteIp(request));
        boolean captchaEnabled = configApi.getBoolean(SysConfigKeys.ACCOUNT_CAPTCHA_ENABLED, true);
        if (!captchaEnabled) {
            return ResponseEntity.ok(Collections.singletonMap("captchaEnabled", false));
        }
        LoginCodeEnum captchaType = resolveCaptchaType();
        Captcha captcha = captchaConfig.getCaptcha(captchaType);
        String uuid = jwtProperties.getCodeKey() + IdUtil.simpleUUID();
        String captchaValue = captcha.text();
        if (captchaType == LoginCodeEnum.ARITHMETIC && captchaValue.contains(".")) {
            captchaValue = captchaValue.split("\\.")[0];
        }
        int defaultExpiration = captchaConfig.getExpiration() == null ? 2 : captchaConfig.getExpiration().intValue();
        int configuredExpiration = configApi.getInt(SysConfigKeys.ACCOUNT_CAPTCHA_EXPIRATION, defaultExpiration);
        int expiration = configuredExpiration > 0 ? configuredExpiration : defaultExpiration;
        redisUtils.set(uuid, captchaValue, expiration, TimeUnit.MINUTES);

        Map<String, Object> imgResult = new HashMap<>(3);
        imgResult.put("captchaEnabled", true);
        imgResult.put("img", captcha.toBase64());
        imgResult.put("uuid", uuid);
        return ResponseEntity.ok(imgResult);
    }

    @Operation(summary = "退出登录")
    @AnonymousDeleteMapping(value = "/logout")
    public ResponseEntity<Object> logout(HttpServletRequest request) {
        String token = jwtTokenHelper.extractBearerToken(request.getHeader(jwtProperties.getHeader()));
        authSessionService.logout(token);
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Operation(summary = "签发 WebSocket 一次性握手凭据")
    @PostMapping(value = "/websocket-ticket")
    public ResponseEntity<Map<String, String>> issueWebSocketTicket(@RequestParam String channel,
                                                                    HttpServletRequest request) {
        String token = jwtTokenHelper.extractBearerToken(request.getHeader(jwtProperties.getHeader()));
        String ticket = authSessionService.issueWebSocketTicket(token, channel);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Collections.singletonMap("ticket", ticket));
    }

    private Map<String, Object> buildUserInfo(AuthUserDetailDto detail) {
        Map<String, Object> profile = new HashMap<>(12);
        profile.put("id", detail.getId());
        profile.put("username", detail.getUsername());
        profile.put("nickName", detail.getNickName());
        profile.put("gender", detail.getGender());
        profile.put("phone", detail.getPhone());
        profile.put("email", detail.getEmail());
        profile.put("avatarName", detail.getAvatarName());
        profile.put("pwdResetTime", detail.getPwdResetTime());
        profile.put("isAdmin", Boolean.TRUE.equals(detail.getSuperAdmin()));
        profile.put("dept", Collections.singletonMap("name", detail.getDeptName() == null ? "" : detail.getDeptName()));

        Set<String> roleCodes = detail.getRoles() == null ? Collections.emptySet() : detail.getRoles();
        Set<String> permissions = detail.getPermissions() == null ? Collections.emptySet() : detail.getPermissions();
        List<Map<String, String>> authorities = new ArrayList<>();
        for (String role : roleCodes) {
            authorities.add(Collections.singletonMap("authority", ElConstant.ROLE_PREFIX + role));
        }
        for (String permission : permissions) {
            authorities.add(Collections.singletonMap("authority", permission));
        }

        Map<String, Object> info = new HashMap<>(4);
        info.put("user", profile);
        info.put("roles", roleCodes);
        info.put("permissions", permissions);
        info.put("authorities", authorities);
        return info;
    }

    private LoginCodeEnum resolveCaptchaType() {
        String configured = configApi.getValue(SysConfigKeys.ACCOUNT_CAPTCHA_TYPE);
        if (configured == null) {
            return captchaConfig.getCodeType() != null ? captchaConfig.getCodeType() : LoginCodeEnum.SPEC;
        }
        if (StringUtils.isBlank(configured)) {
            return LoginCodeEnum.SPEC;
        }
        try {
            return LoginCodeEnum.valueOf(configured.trim().replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warn("无效的登录验证码类型配置 [{}]，已默认回退为 spec", configured);
            return LoginCodeEnum.SPEC;
        }
    }

    private boolean isTooManyRequests(Exception e) {
        return e instanceof BadRequestException bad
                && Integer.valueOf(HttpStatus.TOO_MANY_REQUESTS.value()).equals(bad.getStatus());
    }

    private void reportLoginLog(String username, boolean status, String msg,
                                String requestIp, String browser, String os) {
        authSessionService.reportLoginLog(LoginLogEvent.builder()
                .username(username)
                .status(status)
                .msg(msg)
                .requestIp(requestIp)
                .browser(browser)
                .os(os)
                .createTime(new Timestamp(System.currentTimeMillis()))
                .build());
    }
}
