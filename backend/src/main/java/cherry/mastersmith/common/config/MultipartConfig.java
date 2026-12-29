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
package cherry.mastersmith.common.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

/** 受け取るファイルの大きさの上限。YAML は 5MB、CSV は設定で決まるため、大きい方にする。 */
@Configuration
class MultipartConfig {

    private static final DataSize YAML = DataSize.ofMegabytes(5);

    @Bean
    MultipartConfigElement multipartConfigElement(AppProperties properties) {
        DataSize csv = properties.csv().maxImportSize();
        DataSize file = csv.compareTo(YAML) > 0 ? csv : YAML;
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(file);
        factory.setMaxRequestSize(
                DataSize.ofBytes(file.toBytes() + DataSize.ofMegabytes(1).toBytes()));
        return factory.createMultipartConfig();
    }
}
