# Streamline Dify Proxy

Streamline Dify ProxyはDifyのUIにOAuth2認証（AWS Cognito）とロールベースのアクセス制御機能を追加するリバースプロキシアプリケーションです。

## 概要

本アプリケーションは、Dify（オープンソースのLLMアプリ開発プラットフォーム）のフロントエンドに対してセキュリティ機能を強化します。AWS Cognitoを使用してユーザー認証を行い、ユーザーロールに応じてアクセス制御を実装しています。

### 主な機能

- **OAuth2 認証**: AWS Cognitoを使用したセキュアな認証
- **ロールベースアクセス制御**: ナレッジ管理者とワークフロー開発者の2つのロールをサポート
- **リバースプロキシ**: Difyバックエンドへの透過的なプロキシ機能
- **マルチパートファイルアップロード**: ファイルアップロード機能の完全サポート
- **ヘルスチェック**: アプリケーションの状態監視

### サポートされるユーザーロール

1. **ナレッジ管理者** (`custom:isKnowledgeManager`)
   - データセット（ナレッジベース）の管理が可能
   - ワークフローの作成・編集は制限

2. **ワークフロー開発者** (`custom:isWorkflowDeveloper`) 
   - ワークフロー・アプリケーションの開発が可能
   - データセット管理は制限

3. **両方のロールを持つユーザー**
   - 全ての機能にアクセス可能

## アーキテクチャ

```
[Client Browser] 
    ↓ HTTPS
[Streamline Dify Proxy]
    ↓ OAuth2/OIDC
[AWS Cognito]
    ↓ HTTP
[Dify Backend]
```

## セットアップ

### 前提条件

- Java 17以上
- Gradle 7.x以上
- AWS Cognitoユーザープール（設定済み）
- Difyバックエンドサーバー

### 1. プロジェクトのクローン

```bash
git clone https://github.com/your-repo/streamline-dify-proxy.git
cd streamline-dify-proxy
```

### 2. 設定ファイルの編集

本アプリケーションでは環境に応じて異なる設定ファイルを使用します：

- `src/main/resources/application.yml` - 開発環境用（デフォルト）
- `src/main/resources/application-prod.yml` - 本番環境用

### 3. ビルドと実行

#### 開発環境での実行
```bash
./gradlew bootRun
```

#### 本番環境での実行
```bash
./gradlew build
java -jar -Dspring.profiles.active=prod build/libs/spring-dify-proxy.jar
```

## application.yml 詳細解説

### 開発環境設定 (`application.yml`)

```yaml
server:
  port: 80  # プロキシサーバーのポート番号
```

#### ファイルアップロード設定
```yaml
spring:
  servlet:
    multipart:
      max-file-size: -1        # 最大ファイルサイズ（-1で無制限）
      max-request-size: -1     # 最大リクエストサイズ（-1で無制限）
```

#### OAuth2/OIDC設定（AWS Cognito）
```yaml
spring:
  security:
    oauth2:
      client:
        registration:
          cognito:
            client-id: 1g036nlco94ssnkblg8vbthivr           # CognitoアプリクライアントID
            client-secret: 1k2sola7n6bl1mt5v1vqpb...        # クライアントシークレット
            authorization-grant-type: authorization_code     # 認可フロータイプ
            redirect-uri: http://localhost/login/oauth2/code/cognito  # リダイレクトURI
            scope: email, openid, profile                    # 要求するスコープ
        provider:
          cognito:
            issuer-uri: https://cognito-idp.ap-northeast-1.amazonaws.com/ap-northeast-1_EpGNuPXGe
      resourceserver:
        jwt:
          issuer-uri: https://cognito-idp.ap-northeast-1.amazonaws.com/ap-northeast-1_EpGNuPXGe
          jwk-set-uri: https://cognito-idp.ap-northeast-1.amazonaws.com/ap-northeast-1_EpGNuPXGe/.well-known/jwks.json
```

#### Dify固有設定
```yaml
dify:
  base-url: http://localhost:18080    # Difyバックエンドの URL
  access-control-disabled: false     # アクセス制御機能のON/OFF（false=有効）
  app-ui-enabled: false              # DifyアプリUI機能のON/OFF（false=無効）
```

### 本番環境設定 (`application-prod.yml`)

本番環境では環境変数を使用して設定します：

```yaml
server:
  port: 8080  # 本番環境のポート番号

spring:
  security:
    oauth2:
      client:
        registration:
          cognito:
            client-id: ${DIFY_PROXY_CLIENT_ID}              # 環境変数から取得
            client-secret: ${DIFY_PROXY_CLIENT_SECRET}       # 環境変数から取得
            redirect-uri: https://${DIFY_PROXY_HOST_NAME}/login/oauth2/code/cognito
        provider:
          cognito:
            issuer-uri: ${AWS_COGNITO_URL}                  # 環境変数から取得
      resourceserver:
        jwt:
          issuer-uri: ${AWS_COGNITO_URL}
          jwk-set-uri: ${AWS_COGNITO_URL}/.well-known/jwks.json

dify:
  base-url: ${DIFY_BASE_URL}                              # 環境変数から取得
  access-control-disabled: ${DIFY_ACCESS_CONTROL_DISABLED} # 環境変数から取得
  app-ui-enabled: ${DIFY_APP_UI_ENABLED}                  # 環境変数から取得
```

### 必要な環境変数（本番環境）

| 環境変数名 | 説明 | 例 |
|-----------|------|-----|
| `DIFY_PROXY_CLIENT_ID` | CognitoアプリクライアントID | `1g036nlco94ssnkblg8vbthivr` |
| `DIFY_PROXY_CLIENT_SECRET` | Cognitoクライアントシークレット | `1k2sola7n6bl...` |
| `DIFY_PROXY_HOST_NAME` | プロキシサーバーのホスト名 | `dify-proxy.example.com` |
| `AWS_COGNITO_URL` | CognitoのIssuer URL | `https://cognito-idp.ap-northeast-1.amazonaws.com/ap-northeast-1_EpGNuPXGe` |
| `DIFY_BASE_URL` | DifyバックエンドのURL | `http://dify-backend:5001` |
| `DIFY_ACCESS_CONTROL_DISABLED` | アクセス制御の無効化フラグ | `false` |
| `DIFY_APP_UI_ENABLED` | DifyアプリUIの有効化フラグ | `false` |

## AWS Cognito設定

### 必要なユーザー属性

Cognitoユーザープールで以下のカスタム属性を設定してください：

- `custom:isKnowledgeManager` (Boolean) - ナレッジ管理者フラグ
- `custom:isWorkflowDeveloper` (Boolean) - ワークフロー開発者フラグ

### リダイレクトURI設定

Cognitoアプリクライアントに以下のリダイレクトURIを設定：

- 開発環境: `http://localhost/login/oauth2/code/cognito`
- 本番環境: `https://your-domain.com/login/oauth2/code/cognito`

## アクセス制御動作

### 共通制限事項
- 新規ワークフロー作成（POST `/console/api/apps`）は全ユーザーで禁止
- テンプレートページ（`/explore/apps`）とツールページ（`/tools`）へのアクセス制限

### ナレッジ管理者（Bob）の制限
- ワークフローアプリ（`/app/*`）へのアクセスはデータセット画面にリダイレクト
- ワークフローの更新・削除操作は403エラー

### ワークフロー開発者（Carol）の制限  
- データセット（`/datasets`）へのアクセスはアプリ画面にリダイレクト

## エンドポイント

- `/**` - 全てのリクエストをDifyバックエンドにプロキシ（認証・認可チェック付き）
- `/**/multipart` - マルチパートファイルアップロードの処理
- `/health` - ヘルスチェック用エンドポイント

## ログ設定

Spring Securityのデバッグログが有効になっています：

```yaml
logging:
  level:
    org.springframework.security: DEBUG
```

## ビルド設定

### 技術スタック

- **Java**: 17
- **Spring Boot**: 3.3.5
- **Spring Security**: OAuth2クライアント・リソースサーバー機能
- **Apache HttpComponents**: HTTP通信ライブラリ
- **Gradle**: ビルドツール

### 主要依存関係

```gradle
dependencies {
    implementation "org.springframework.boot:spring-boot-starter-web"
    implementation "org.springframework.boot:spring-boot-starter-oauth2-client"
    implementation "org.springframework.boot:spring-boot-starter-oauth2-resource-server"
    implementation "org.apache.httpcomponents.client5:httpclient5"
    // その他の依存関係...
}
```

## デプロイメント

### Docker化

```dockerfile
FROM openjdk:17-jre-slim
COPY build/libs/spring-dify-proxy.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "-Dspring.profiles.active=prod", "/app.jar"]
```

### 環境変数設定例

```bash
export DIFY_PROXY_CLIENT_ID="your-cognito-client-id"
export DIFY_PROXY_CLIENT_SECRET="your-cognito-client-secret"
export DIFY_PROXY_HOST_NAME="dify-proxy.example.com"
export AWS_COGNITO_URL="https://cognito-idp.region.amazonaws.com/your-user-pool-id"
export DIFY_BASE_URL="http://dify-backend:5001"
export DIFY_ACCESS_CONTROL_DISABLED="false"
export DIFY_APP_UI_ENABLED="false"
```

## トラブルシューティング

### よくある問題

1. **Cognitoリダイレクトエラー**
   - リダイレクトURIがCognitoアプリクライアントに正しく設定されているか確認

2. **権限エラー**
   - ユーザーにカスタム属性（`custom:isKnowledgeManager`、`custom:isWorkflowDeveloper`）が設定されているか確認

3. **プロキシ接続エラー**
   - `dify.base-url`設定がDifyバックエンドに正しく接続できるか確認

## ライセンス

MIT License - 詳細は [LICENSE](LICENSE) ファイルを参照してください。

## 貢献

プルリクエストやイシューの報告を歓迎します。

## サポート

質問やサポートが必要な場合は、GitHubのイシューを作成してください。