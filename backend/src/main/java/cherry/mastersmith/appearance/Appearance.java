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

import com.fasterxml.jackson.annotation.JsonProperty;

/** アプリ全体の外観（UI-020）。 */
public record Appearance(Brand brand, FontFamily fontFamily) {

    /** ブランドカラー。画面の部品での名前（小文字）でやり取りする */
    public enum Brand {
        @JsonProperty("blue")
        BLUE,
        @JsonProperty("green")
        GREEN,
        @JsonProperty("purple")
        PURPLE,
        @JsonProperty("orange")
        ORANGE
    }

    public enum FontFamily {
        /** ゴシック */
        @JsonProperty("sans")
        SANS,
        /** 明朝 */
        @JsonProperty("serif")
        SERIF
    }
}
