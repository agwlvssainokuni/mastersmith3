/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.mastersmith.account;

import cherry.mastersmith.account.MyAccountService.PasswordChange;
import cherry.mastersmith.account.MyAccountService.Preferences;
import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.auth.RequestLimiter;
import cherry.mastersmith.auth.SessionResponses;
import cherry.mastersmith.auth.UserView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 自分の設定の API。 */
@RestController
@RequestMapping("/api/me")
class MyAccountController {

    private final MyAccountService service;
    private final SessionResponses responses;
    private final RequestLimiter limiter;

    MyAccountController(MyAccountService service, SessionResponses responses, RequestLimiter limiter) {
        this.service = service;
        this.responses = responses;
        this.limiter = limiter;
    }

    @GetMapping("/preferences")
    UserView get(@AuthenticationPrincipal LoginUser user) {
        return service.get(user.id());
    }

    @PutMapping("/preferences")
    UserView update(@RequestBody Preferences body, @AuthenticationPrincipal LoginUser user) {
        return service.update(user.id(), body);
    }

    /** 今のパスワードを試し続けられないよう、回数を抑える。 */
    @PostMapping("/password")
    ResponseEntity<SessionResponses.SessionView> changePassword(
            @RequestBody PasswordChange body, @AuthenticationPrincipal LoginUser user, HttpServletRequest request) {
        limiter.check(request);
        return responses.of(service.changePassword(user.id(), body));
    }
}
