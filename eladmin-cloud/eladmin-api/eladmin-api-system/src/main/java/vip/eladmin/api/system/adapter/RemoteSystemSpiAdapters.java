package vip.eladmin.api.system.adapter;

import lombok.RequiredArgsConstructor;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.common.api.MailApi;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.model.MailMessage;

/**
 * 远程 UserApi 与 MailApi 适配器
 */
@RequiredArgsConstructor
public class RemoteSystemSpiAdapters {

    @RequiredArgsConstructor
    public static class RemoteUserApi implements UserApi {
        private final SystemInternalClient client;

        @Override
        public LoginUser getByUsername(String username) {
            return client.getUserByUsername(username);
        }

        @Override
        public LoginUser getById(Long userId) {
            return client.getUserById(userId);
        }
    }

    @RequiredArgsConstructor
    public static class RemoteMailApi implements MailApi {
        private final SystemInternalClient client;

        @Override
        public void send(MailMessage message) {
            client.sendMail(message);
        }
    }
}
