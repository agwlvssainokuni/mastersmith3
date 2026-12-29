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
package cherry.mastersmith.appearance;

import cherry.mastersmith.auth.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 外観の設定の API（管理者だけ）。読むのは {@code /api/public-settings}。 */
@RestController
@RequestMapping("/api/admin/appearance")
class AppearanceAdminController {

    private final AppearanceService service;

    AppearanceAdminController(AppearanceService service) {
        this.service = service;
    }

    @PutMapping
    Appearance change(@RequestBody Appearance body, @AuthenticationPrincipal LoginUser user) {
        return service.change(body, user.id());
    }
}
