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

import cherry.mastersmith.account.PasswordResetService.ResetRequest;
import cherry.mastersmith.account.RegistrationService.InvitedView;
import cherry.mastersmith.account.RegistrationService.RegistrationRequest;
import cherry.mastersmith.auth.RequestLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** ログインなしで使える、登録とパスワードの再設定の API。接続元ごとに回数を抑える（COM-022）。 */
@RestController
class PublicAccountController {

    record TokenRequest(String token) {
        @Override
        public String toString() {
            return "TokenRequest[***]";
        }
    }

    record EmailRequest(String email) {}

    private final RegistrationService registration;
    private final PasswordResetService passwordReset;
    private final RequestLimiter limiter;

    PublicAccountController(
            RegistrationService registration, PasswordResetService passwordReset, RequestLimiter limiter) {
        this.registration = registration;
        this.passwordReset = passwordReset;
        this.limiter = limiter;
    }

    @PostMapping("/api/registration/verify")
    InvitedView verifyRegistration(@RequestBody TokenRequest body, HttpServletRequest request) {
        limiter.check(request);
        return registration.verify(body.token());
    }

    @PostMapping("/api/registration/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completeRegistration(@RequestBody RegistrationRequest body, HttpServletRequest request) {
        limiter.check(request);
        registration.complete(body);
    }

    @PostMapping("/api/password-reset/request")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void requestReset(@RequestBody EmailRequest body, HttpServletRequest request) {
        limiter.check(request);
        passwordReset.request(body.email());
    }

    @PostMapping("/api/password-reset/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verifyReset(@RequestBody TokenRequest body, HttpServletRequest request) {
        limiter.check(request);
        passwordReset.verify(body.token());
    }

    @PostMapping("/api/password-reset/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completeReset(@RequestBody ResetRequest body, HttpServletRequest request) {
        limiter.check(request);
        passwordReset.complete(body);
    }
}
