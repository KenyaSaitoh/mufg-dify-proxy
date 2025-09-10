package jp.co.signpost.spchat.difyproxy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@RestController
public class DifyProxyController {
    private static final String UPLOAD_FILE_PARAM_NAME = "file";
    private static final String LOCATION_HEADER_NAME = "Location";
    private static final String CONTENT_LENGTH_HEADER_NAME = "Content-Length";
    private static final String TRANSFER_ENCODING_HEADER_NAME = "Transfer-Encoding";
    private static final String USERNAME_CLAIM = "username";
    private static final String KNOWLEDGE_MANAGER_CLAIM = "custom:isKnowledgeManager";
    private static final String WORKFLOW_DEVELOPER_CLAIM = "custom:isWorkflowDeveloper";
    private static final String SPRING_SEC_CONTINUE_PARAM = "continue";

    private static final Logger logger = LoggerFactory
            .getLogger(DifyProxyController.class);

    // dify.base.urlプロパティからバックエンドのベースURLを取得
    @Value("${dify.base-url}")
    private String difyBaseUrl;

    // dify.access-control-disabledプロパティから、アクセス制御不要フラグを取得
    @Value("${dify.access-control-disabled:false}")
    private boolean accessControlDisabled;

    private final RestTemplate restTemplate;

    public DifyProxyController(RestTemplateBuilder builder) {
        this.restTemplate = builder.build();
    }

    // すべてのリクエストを処理
    @RequestMapping(value = "/**")
    public ResponseEntity<?> handleRequest(HttpServletRequest request,
            HttpServletResponse response,
            @RequestBody(required = false) byte[] requestBody,
            @AuthenticationPrincipal OidcUser oidcUser) throws IOException {

        //
        String requestURI = request.getRequestURI();
        String queryString = request.getQueryString();
        String requestUrl = "";
        if (queryString != null &&
                ! SPRING_SEC_CONTINUE_PARAM.equals(queryString)) {
            requestUrl = requestURI + "?" + queryString;
        } else {
            requestUrl = requestURI;
        }

        logger.info("{} request received with URL:{}.",
                request.getMethod(), requestUrl);

        // POSTメソッドかつURLが /console/api/login の場合にボディをダンプ
        if (request.getMethod().equals("POST") && requestURI.equals("/console/api/login")) {
            // リクエストヘッダーをログ出力
            Enumeration<String> headerNames = request.getHeaderNames();
            if (headerNames != null) {
                while (headerNames.hasMoreElements()) {
                    String headerName = headerNames.nextElement();
                    String headerValue = request.getHeader(headerName);
                    logger.info("Header: {} = {}", headerName, headerValue);
                }
            } else {
                logger.info("No headers found for /console/api/login.");
            }

            // リクエストボディをログ出力
            if (requestBody != null) {
                logger.info("Request body for /console/api/login: {}", new String(requestBody, StandardCharsets.UTF_8));
            } else {
                logger.info("Request body for /console/api/login is empty.");
            }
        }

        if (oidcUser == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Please login by AWS Cognito again.");
        }

        // OidcUserにリクエストURLに対するアクセス権限があるかどうかを判定する
        // OidcUserInfo、OidcIdTokenを取得する
        OidcUserInfo userInfo = oidcUser.getUserInfo();
        OidcIdToken oidcIdToken = oidcUser.getIdToken();

        // ユーザー名
        String username = userInfo.getClaimAsString(USERNAME_CLAIM);

        // ナレッジ管理者かどうか
        boolean isKnowledgeManager = oidcIdToken
                .getClaimAsBoolean(KNOWLEDGE_MANAGER_CLAIM);

        // ワークフロー開発者かどうか
        boolean isWorkflowDeveloper = oidcIdToken
                .getClaimAsBoolean(WORKFLOW_DEVELOPER_CLAIM);

        logger.info(
                "User - Username:{}, isKnowledgeManager:{}, isWorkflowDeveloper:{}",
                username, isKnowledgeManager, isWorkflowDeveloper);

        // 「GETメソッドかつ静的コンテンツ」以外の場合は、アクセスをチェックする
        if (! ("GET".equals(request.getMethod())
                && (requestUrl.endsWith(".js")
                        || requestUrl.endsWith(".css")
                        || requestUrl.endsWith(".ico")
                        || requestUrl.endsWith(".png")
                        || requestUrl.endsWith(".svg")))) {

            // accessControlDisabledがfalseの場合のみ、アクセス制御を行う
            ResponseEntity<?> accessCheckResult = null;
            if (! accessControlDisabled) {
                accessCheckResult = AccessControlHelper.handleAccessControl(
                        request.getMethod(), requestUrl, isKnowledgeManager,
                        isWorkflowDeveloper, response);
            }

            // アクセス制御の結果がnull以外の場合（アクセスNGだった場合）、その結果を返す
            if (accessCheckResult != null) {
                return accessCheckResult;
            }
        }

        // ターゲットURLを生成する（クエリ文字列を含む）
        String targetUrl = difyBaseUrl + requestUrl;

        // HTTPメソッドとヘッダーを設定する
        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        HttpHeaders requestHeaders = new HttpHeaders();
        Collections.list(request.getHeaderNames()).forEach(headerName -> {
            List<String> headerValues = Collections.list(request.getHeaders(headerName));

            // next-urlヘッダーが存在する場合、値の先頭にgetProxyBaseURL(request)の結果を追加する
            if ("next-url".equalsIgnoreCase(headerName)) {
                String proxyBaseUrl = getProxyBaseURL(request);
                headerValues = headerValues.stream()
                        .map(value -> proxyBaseUrl + value)
                        .collect(Collectors.toList());
            }
            requestHeaders.put(headerName, headerValues);
        });

        // HttpEntityを生成する
        HttpEntity<byte[]> entity = new HttpEntity<>(requestBody, requestHeaders);

        // Difyにリクエストを送信し、レスポンスを取得する
        ResponseEntity<byte[]> responseEntity = null;
        try {
            responseEntity = restTemplate.exchange(targetUrl, method,
                    entity, byte[].class);

        } catch (HttpClientErrorException hcee) {
            logger.warn("Dify response => " + hcee.getMessage());
        }

        // Difyからの応答が空だった場合は、そのまま返す
        if (responseEntity == null) {
            return null;
        }

        // レスポンスヘッダーのコピーとリダイレクトURLの置換を共通メソッドで実行
        HttpHeaders responseHeaders = replaceRedirectLocation(
                responseEntity.getHeaders(), request);

        // クライアントへのレスポンス作成
        return ResponseEntity.status(responseEntity.getStatusCode())
                .headers(responseHeaders)
                .body(responseEntity.getBody());
    }

    // マルチパートリクエストを処理
    @PostMapping(value = "/**", consumes = "multipart/form-data")
    public ResponseEntity<?> handleMultipartPost(HttpServletRequest request,
            HttpServletResponse response,
            @RequestParam(UPLOAD_FILE_PARAM_NAME) MultipartFile file,
            @AuthenticationPrincipal OidcUser oidcUser) throws IOException {

        // ターゲットURLを生成する
        String targetUrl = difyBaseUrl + request.getRequestURI();
        String queryString = request.getQueryString();
        if (queryString != null) {
            targetUrl += "?" + queryString;
        }

        // マルチパートデータを構成する
        MultiValueMap<String, Object> multipartData = new LinkedMultiValueMap<>();
        multipartData.add(UPLOAD_FILE_PARAM_NAME, new MultipartFileResource(file));

        // ヘッダーを設定する
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        Collections.list(request.getHeaderNames()).forEach(headerName -> {
            if (! headerName.equalsIgnoreCase(CONTENT_LENGTH_HEADER_NAME)
                    && !headerName.equalsIgnoreCase(TRANSFER_ENCODING_HEADER_NAME)) {
                headers.set(headerName, request.getHeader(headerName));
            }
        });

        // HttpEntityにマルチパートデータをセットする
        HttpEntity<MultiValueMap<String, Object>> entity =
                new HttpEntity<>(multipartData, headers);

        // RestTemplateのセットアップ（Apache HttpComponents利用）
        RestTemplate uploadRestTemplate = new RestTemplate(
                new BufferingClientHttpRequestFactory(
                        new HttpComponentsClientHttpRequestFactory()));

        // リクエストを送信しレスポンスを取得する
        ResponseEntity<byte[]> responseEntity = uploadRestTemplate.exchange(
                targetUrl, HttpMethod.POST, entity, byte[].class);

        // レスポンスヘッダーのコピーとリダイレクトURLの置換を共通メソッドで実行する
        HttpHeaders responseHeaders = replaceRedirectLocation(
                responseEntity.getHeaders(), request);

        // クライアントへのレスポンス作成する
        return ResponseEntity.status(responseEntity.getStatusCode())
                .headers(responseHeaders)
                .body(responseEntity.getBody());
    }

    // MultipartFileをResourceとして扱うためのクラス
    class MultipartFileResource extends ByteArrayResource {
        private final MultipartFile file;

        public MultipartFileResource(MultipartFile file) {
            super(getFileBytes(file));
            this.file = file;
        }

        @Override
        public String getFilename() {
            return file.getOriginalFilename();
        }

        // ファイルのバイト配列を取得し、IOExceptionを処理する
        private static byte[] getFileBytes(MultipartFile file) {
            try {
                return file.getBytes();
            } catch (IOException e) {
                throw new RuntimeException("Failed to get bytes from MultipartFile", e);
            }
        }
    }

    // レスポンスヘッダ（"location"）を書き換えるための置換メソッド
    private HttpHeaders replaceRedirectLocation(
            HttpHeaders originalHeaders, HttpServletRequest request) {
        HttpHeaders responseHeaders = new HttpHeaders();
        originalHeaders.forEach((key, values) -> {
            if (LOCATION_HEADER_NAME.equalsIgnoreCase(key)) {
                String location = values.get(0);
                String proxiedLocation = location.replace(difyBaseUrl,
                        getProxyBaseURL(request));
                logger.info("Redirect Location (Rewritten): {}", proxiedLocation);
                responseHeaders.add(LOCATION_HEADER_NAME, proxiedLocation);
            } else {
                responseHeaders.put(key, values);
            }
        });
        return responseHeaders;
    }

    // このプロキシーのベースURLを取得する
    private String getProxyBaseURL(HttpServletRequest request) {
        return request.getScheme() + "://" + request.getServerName() +
                (request.getServerPort() != 80
                && request.getServerPort() != 443 ?
                        ":" + request.getServerPort() // true
                        : ""); // false
    }
}