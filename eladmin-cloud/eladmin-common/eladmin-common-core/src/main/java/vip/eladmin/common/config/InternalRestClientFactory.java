package vip.eladmin.common.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.RestClient;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.utils.JsonUtils;
import java.net.URI;

/** 统一配置内部 HTTP 调用，保留 Boot 的定制器，不影响业务自行创建的 RestClient。 */
public class InternalRestClientFactory {

    private final ObjectProvider<RestClient.Builder> builders;
    private final InternalAuthProperties auth;
    private final SimpleClientHttpRequestFactory requests;

    public InternalRestClientFactory(ObjectProvider<RestClient.Builder> builders, InternalAuthProperties auth,
                                     int connectTimeoutMs, int readTimeoutMs) {
        this.builders = builders;
        this.auth = auth;
        this.requests = buildRequestFactory(connectTimeoutMs, readTimeoutMs);
    }

    public RestClient create(String baseUrl, ClientHttpRequestInterceptor loadBalancer) {
        return buildClient(baseUrl, loadBalancer, requests);
    }

    public RestClient create(String baseUrl, ClientHttpRequestInterceptor loadBalancer,
                             int connectTimeoutMs, int readTimeoutMs) {
        return buildClient(baseUrl, loadBalancer, buildRequestFactory(connectTimeoutMs, readTimeoutMs));
    }

    private RestClient buildClient(String baseUrl, ClientHttpRequestInterceptor loadBalancer,
                                   SimpleClientHttpRequestFactory requestFactory) {
        RestClient.Builder builder = builders.getIfAvailable(RestClient::builder).clone()
                .requestFactory(requestFactory)
                .configureMessageConverters(converters -> converters.registerDefaults()
                        .withJsonConverter(new JacksonJsonHttpMessageConverter(JsonUtils.mapper())));
        if (baseUrl != null) {
            builder.baseUrl(baseUrl);
        }
        if (loadBalancer != null && (baseUrl == null || !isDirectAddress(baseUrl))) {
            builder.requestInterceptor(loadBalancer);
        }
        builder.requestInterceptor((request, body, execution) -> {
            request.getHeaders().set(SecurityConstants.HEADER_INTERNAL_TOKEN, auth.getInternalSecret());
            return execution.execute(request, body);
        });
        return builder.build();
    }

    private static SimpleClientHttpRequestFactory buildRequestFactory(int connectTimeoutMs, int readTimeoutMs) {
        if (connectTimeoutMs <= 0 || readTimeoutMs <= 0) {
            throw new IllegalArgumentException("内部 HTTP 连接与读取超时必须大于 0");
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        return factory;
    }

    private boolean isDirectAddress(String baseUrl) {
        String host = URI.create(baseUrl).getHost();
        return host != null && ("localhost".equalsIgnoreCase(host) || host.contains(":")
                || host.matches("[0-9]+(\\.[0-9]+){3}"));
    }
}
