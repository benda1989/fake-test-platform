package org.jeecg.modules.community;

import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class RegistrationController {
    private final Accounts accounts;

    RegistrationController(Accounts accounts) { this.accounts = accounts; }

    public record Registration(String username, String password) {}

    @PostMapping("/community/public/register")
    public ResponseEntity<?> register(@RequestBody Registration input) {
        try {
            String login = accounts.createMember(input.username(), input.password());
            return ResponseEntity.status(201).body(Map.of("username", login));
        } catch (DuplicateKeyException e) {
            return ResponseEntity.status(409).body(Map.of("message", "该账号已被使用，请换一个账号或直接登录"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
