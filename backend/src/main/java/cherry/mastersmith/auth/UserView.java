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
package cherry.mastersmith.auth;

import cherry.mastersmith.user.User;

/** ログインしている人に返す、自分の情報 */
public record UserView(
        long id,
        String email,
        String displayName,
        boolean admin,
        String language,
        String theme,
        String fontSize,
        String timeZone) {

    public static UserView of(User user) {
        return new UserView(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.isAdmin(),
                user.getLanguage(),
                user.getTheme(),
                user.getFontSize(),
                user.getTimeZone());
    }
}
