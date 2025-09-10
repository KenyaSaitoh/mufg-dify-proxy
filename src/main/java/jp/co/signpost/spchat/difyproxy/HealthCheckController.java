package jp.co.signpost.spchat.difyproxy;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthCheckController {

    // ヘルスチェック用のリクエストを処理
    @GetMapping(value = "/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.ok().build();
    }
}