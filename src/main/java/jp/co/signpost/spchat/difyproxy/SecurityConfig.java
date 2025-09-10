package jp.co.signpost.spchat.difyproxy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger logger =
            LoggerFactory.getLogger(SecurityConfig.class);

    // dify.app-ui-enabledプロパティからDifyのUI可否フラグLを取得
    @Value("${dify.app-ui-enabled:false}")
    private boolean appUiEnabled;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        logger.info("[ SecurityConfig#filterChain ]");
        logger.info("app-ui-enabled = {}", appUiEnabled);

        // === 認可設定 ===
        http.authorizeHttpRequests(authorize -> {
            // 静的コンテンツ（css, js, imagesなど）は常に許可
            authorize.requestMatchers(PathRequest.toStaticResources()
                    .atCommonLocations()).permitAll();

            // app-ui-enabled がfalseの場合のみ"/chat/**"、"/workflow/**"をブロック
            if (! appUiEnabled) {
                authorize.requestMatchers("/chat/**").denyAll();
                authorize.requestMatchers("/workflow/**").denyAll();
            }

            // 認証が必要なパス
            authorize.requestMatchers(
                    "/",
                    "/signin",
                    "/apps",
                    "/app/**",
                    "/explore/**",
                    "/tools/**",
                    "/console/**",
                    "/datasets/**"
            ).authenticated();

            // それ以外のすべてのリクエストは許可
            authorize.anyRequest().permitAll();
        });

        // OAuth2ログイン設定
        http.oauth2Login(oauth2 -> oauth2
            .userInfoEndpoint(userInfo ->
                userInfo.oidcUserService(new OidcUserService())
            )
        );

        // インラインフレーム内でも同一オリジンからは表示を許可
        http.headers(headers -> headers
                .frameOptions(frameOptions -> frameOptions.sameOrigin())
        );

        // CSRF チェックを無効化（必要に応じて設定）
        http.csrf(csrf -> csrf.disable());

        return http.build();
    }
}