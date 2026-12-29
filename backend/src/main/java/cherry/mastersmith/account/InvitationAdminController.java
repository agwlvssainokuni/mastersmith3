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

import cherry.mastersmith.account.InvitationService.InvitationView;
import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.common.web.PageView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 招待の API（管理者だけ）。 */
@RestController
@RequestMapping("/api/admin/invitations")
class InvitationAdminController {

    record InviteRequest(String email, String language) {}

    /** 招待は確定した。メールを送れたかは別に伝える */
    record SentView(boolean mailSent) {}

    private final InvitationService service;

    InvitationAdminController(InvitationService service) {
        this.service = service;
    }

    @GetMapping
    PageView<InvitationView> list(@RequestParam(defaultValue = "1") int page) {
        return service.list(page);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SentView invite(@RequestBody InviteRequest body, @AuthenticationPrincipal LoginUser user) {
        return new SentView(service.invite(body.email(), body.language(), user.id()));
    }

    @PostMapping("/{id}/resend")
    SentView resend(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        return new SentView(service.resend(id, user.id()));
    }

    @PostMapping("/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.cancel(id, user.id());
    }
}
