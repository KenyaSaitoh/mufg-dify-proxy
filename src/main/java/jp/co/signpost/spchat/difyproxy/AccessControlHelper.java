package jp.co.signpost.spchat.difyproxy;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import jakarta.servlet.http.HttpServletResponse;

public class AccessControlHelper {
    private static final Logger logger = LoggerFactory
            .getLogger(AccessControlHelper.class);

    private static final String DIFY_CONSOLE_API_APPS = "/console/api/apps";
    private static final String DIFY_EXPLORE_URL = "/explore/apps";
    private static final String DIFY_TOOLS_URL = "/tools";
    private static final String DIFY_CREATE_FROM_TEMPLATE_URL = "/console/api/explore/apps";
    private static final String DIFY_CREATE_FROM_IMPORT_URL = "/console/api/apps/import";
    private static final String DIFY_APPS_URL = "/apps";
    private static final String DIFY_APP_URL = "/app/"; // この後ろの"/"が"apps"と識別する上で重要"
    private static final String DIFY_KNOWLEDGE_URL = "/datasets";

    public static ResponseEntity<?> handleAccessControl(String requestMethod,
            String requestUrl,
            boolean isKnowledgeManager,
            boolean isWorkflowDeveloper,
            HttpServletResponse response) throws IOException {

        // ナレッジ管理者でもワークフロー開発者でもない場合
        if (! isKnowledgeManager && ! isWorkflowDeveloper) {
            logger.info("User is not a KnowledgeManager or WorkflowDeveloper.");
            // 401で応答する
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Access denied: You do not have permission to access this resource.");
        }

        // 以降は、ナレッジ管理者またはワークフロー開発者共通の処理

        // ワークフローの新規開発（POSTメソッドでURLが"/console/api/apps"）は
        // NGとする（403応答する）
        // ワークフローを新規開発しようとすると、DifyのUIが何故かくるくる回ってしまう事象の
        // 発生抑止も兼ねている
        if ("POST".equals(requestMethod) && requestUrl.equals(DIFY_CONSOLE_API_APPS)) {
            logger.info("New workflow creation is not permitted.");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        // ナレッジマネージャであり、ワークフロー開発者ではない場合【Bob】
        if (isKnowledgeManager && ! isWorkflowDeveloper) {

            // URLが"/app/～"の操作は、強制的にリダイレクトする
            if (requestUrl.startsWith(DIFY_APP_URL)) {
                logger.info("User is not a WorkflowDeveloper. Redirecting to {}.",
                        DIFY_KNOWLEDGE_URL);
                response.sendRedirect(DIFY_KNOWLEDGE_URL);
                return ResponseEntity.status(HttpStatus.PERMANENT_REDIRECT).build();
            }

            // テンプレートページまたはツールページへのアクセスはNGとするため、
            // "/apps"へリダイレクトする
            if (requestUrl.startsWith(DIFY_EXPLORE_URL)
                    || requestUrl.startsWith(DIFY_TOOLS_URL)) {
                logger.info("Template page or tool page is not permitted. Redirecting to {}.",
                        DIFY_KNOWLEDGE_URL);
                response.sendRedirect(DIFY_KNOWLEDGE_URL);
                return ResponseEntity.status(HttpStatus.PERMANENT_REDIRECT).build();
            }

            // ワークフローのテンプレートからの開発や、DSLインポートからの開発は、
            // 403応答する（リダイレクトは効かない）
            if (requestUrl.equals(DIFY_CREATE_FROM_TEMPLATE_URL)
                    || requestUrl.equals(DIFY_CREATE_FROM_IMPORT_URL)) {
                logger.info("New workflow creation from template is not permitted.");
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Access denied: You do not have permission to access this resource.");
            }

            // ワークフローの更新や削除は、403応答する（リダイレクトは効かない）
            if (("PUT".equals(requestMethod) || "DELETE".equals(requestMethod))
                    && requestUrl.startsWith(DIFY_CONSOLE_API_APPS)) {
                logger.info("User is not a WorkflowDeveloper. Redirecting to {}.",
                        DIFY_KNOWLEDGE_URL);
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Access denied: You do not have permission to access this resource.");
            }
        }

        // ワークフロー開発者であり、ナレッジ管理者ではない場合【Carol】
        if (! isKnowledgeManager && isWorkflowDeveloper) {

            // URLが"/datasets/～"の操作は、強制的にリダイレクトする
            if (requestUrl.startsWith(DIFY_KNOWLEDGE_URL)) {
                logger.info("User is not a KnowledgeManager. Redirecting to {}.",
                        DIFY_APPS_URL);
                response.sendRedirect(DIFY_APPS_URL);
                return ResponseEntity.status(HttpStatus.PERMANENT_REDIRECT).build();
            }

            // テンプレートページまたはツールページへのアクセスはNGとするため、
            // "/apps"へリダイレクトする
            if (requestUrl.startsWith(DIFY_EXPLORE_URL)
                    || requestUrl.startsWith(DIFY_TOOLS_URL)) {
                logger.info("Template page or tool page is not permitted. Redirecting to {}.",
                        DIFY_APPS_URL);
                response.sendRedirect(DIFY_APPS_URL);
                return ResponseEntity.status(HttpStatus.PERMANENT_REDIRECT).build();
            }
        }

        // アクセスチェックの結果がすべての問題ない場合は、許可させるためにnullを返す
        return null;
    }
}