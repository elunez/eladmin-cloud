package vip.eladmin.system.auth.service;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.model.OnlineUserDto;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.model.resp.OnlineUserExportVo;
import vip.eladmin.system.websocket.WebSocketBroadcaster;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 在线用户查询、导出与跨实例强退服务（共享 Redis 会话 + Redis Pub/Sub 关闭 WS）
 */
@Service
@RequiredArgsConstructor
public class OnlineUserService {

    private final JwtTokenHelper jwtTokenHelper;
    private final RedisUtils redisUtils;
    private final WebSocketBroadcaster webSocketBroadcaster;

    public PageResult<OnlineUserDto> getAll(String username, Pageable pageable) {
        List<OnlineUserDto> onlineUserDtos = getAll(username);
        int pageNumber = Math.max(0, pageable.getPageNumber() - 1);
        return PageUtil.toPage(
                PageUtil.paging(pageNumber, pageable.getPageSize(), onlineUserDtos),
                onlineUserDtos.size()
        );
    }

    public List<OnlineUserDto> getAll(String username) {
        String prefix = jwtTokenHelper.sessionKeyPrefix();
        List<OnlineUserDto> users = new ArrayList<>();
        for (String key : redisUtils.scan(prefix + "*")) {
            if (!key.startsWith(prefix)) {
                continue;
            }
            OnlineSession session = redisUtils.get(key, OnlineSession.class);
            if (session == null || session.getUser() == null) {
                continue;
            }
            OnlineUserDto user = session.getUser();
            if (StringUtils.isBlank(username) || user.getUserName().contains(username)) {
                users.add(user);
            }
        }
        users.sort(Comparator.comparing(OnlineUserDto::getLoginTime).reversed());
        return users;
    }

    public void kickOutSessions(Set<String> sessionIds) {
        sessionIds.forEach(sessionId -> {
            redisUtils.del(jwtTokenHelper.sessionKey(sessionId));
            webSocketBroadcaster.closeSession(sessionId);
        });
    }

    public void kickOutForUsername(String username) {
        if (StringUtils.isBlank(username)) {
            return;
        }
        String prefix = jwtTokenHelper.sessionKeyPrefix(username);
        String globalPrefix = jwtTokenHelper.sessionKeyPrefix();
        String[] keys = redisUtils.scan(prefix + "*", true).stream()
                .filter(key -> key.startsWith(prefix))
                .toArray(String[]::new);
        redisUtils.del(keys);
        for (String key : keys) {
            webSocketBroadcaster.closeSession(key.substring(globalPrefix.length()));
        }
    }

    public void download(List<OnlineUserDto> all, HttpServletResponse response) throws IOException {
        List<OnlineUserExportVo> list = new ArrayList<>();
        for (OnlineUserDto user : all) {
            OnlineUserExportVo vo = new OnlineUserExportVo();
            vo.setUserName(user.getUserName());
            vo.setDept(user.getDept());
            vo.setIp(user.getIp());
            vo.setAddress(user.getAddress());
            vo.setBrowser(user.getBrowser());
            vo.setLoginTime(user.getLoginTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, OnlineUserExportVo.class, response);
    }
}
