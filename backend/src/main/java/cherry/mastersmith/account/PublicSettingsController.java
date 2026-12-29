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

import cherry.mastersmith.appearance.Appearance;
import cherry.mastersmith.appearance.AppearanceService;
import cherry.mastersmith.common.config.AppProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** ログインの前の画面にも要る設定（COM-010 の公開の API）。 */
@RestController
class PublicSettingsController {

    /** @param mailAvailable メールを使う機能（招待・再設定）を使えるか */
    record PublicSettings(int passwordMinLength, boolean mailAvailable, Appearance appearance) {}

    private final AppProperties properties;
    private final AppearanceService appearances;

    PublicSettingsController(AppProperties properties, AppearanceService appearances) {
        this.properties = properties;
        this.appearances = appearances;
    }

    @GetMapping("/api/public-settings")
    PublicSettings get() {
        return new PublicSettings(
                properties.auth().passwordMinLength(), properties.mail().configured(), appearances.get());
    }
}
