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
package cherry.mastersmith.common.web;

import cherry.mastersmith.common.csv.Spool;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;

/** 書き終えた CSV を送る。 */
public final class CsvResponse {

    private static final Logger log = LoggerFactory.getLogger(CsvResponse.class);

    private CsvResponse() {}

    public static void send(Spool spool, HttpServletResponse response) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"records.csv\"");
        response.setContentLengthLong(spool.size());
        try {
            spool.copyTo(response.getOutputStream());
        } catch (IOException e) {
            // 受け取る側が、途中でやめた。応答は始まっているので、エラー応答には変えられない
            log.info("CSV を送り終える前に、接続が切れました");
        }
    }
}
