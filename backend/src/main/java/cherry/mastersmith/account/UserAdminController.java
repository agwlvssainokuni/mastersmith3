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

import cherry.mastersmith.account.UserAdminService.UserRow;
import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.common.web.PageView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 利用者の管理の API（管理者だけ）。 */
@RestController
@RequestMapping("/api/admin/users")
class UserAdminController {

    record UpdateRequest(String displayName, String language) {}

    private final UserAdminService service;

    UserAdminController(UserAdminService service) {
        this.service = service;
    }

    @GetMapping
    PageView<UserRow> list(@RequestParam(defaultValue = "") String text, @RequestParam(defaultValue = "1") int page) {
        return service.list(text, page);
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable long id, @RequestBody UpdateRequest body, @AuthenticationPrincipal LoginUser user) {
        service.update(id, body.displayName(), body.language(), user.id());
    }

    @PostMapping("/{id}/grant-admin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void grantAdmin(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.setAdmin(id, true, user.id());
    }

    @PostMapping("/{id}/revoke-admin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeAdmin(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.setAdmin(id, false, user.id());
    }

    @PostMapping("/{id}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void suspend(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.setSuspended(id, true, user.id());
    }

    @PostMapping("/{id}/resume")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resume(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.setSuspended(id, false, user.id());
    }

    @PostMapping("/{id}/reset-login-failures")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetLoginFailures(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.resetLoginFailures(id, user.id());
    }
}
