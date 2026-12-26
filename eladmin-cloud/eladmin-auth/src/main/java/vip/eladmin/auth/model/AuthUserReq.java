package vip.eladmin.auth.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录请求参数
 */
@Data
public class AuthUserReq {

    @NotBlank(message = "用户名不能为空")
    @Schema(description = "用户名")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Schema(description = "RSA 加密后的密码")
    private String password;

    @Schema(description = "验证码")
    private String code;

    @Schema(description = "验证码 Redis Key")
    private String uuid = "";
}
