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
package cherry.mastersmith.dsl;

import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.dsl.DslRevision.Source;
import cherry.mastersmith.dsl.DslService.Download;
import cherry.mastersmith.dsl.DslService.PreviewView;
import cherry.mastersmith.dsl.DslService.RevisionView;
import cherry.mastersmith.dsl.DslService.StatusView;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** DSL の管理の API（管理者だけ。DSL-030）。 */
@RestController
@RequestMapping("/api/admin/dsl")
class DslAdminController {

    private static final String YAML = "application/yaml";

    record ApplyRequest(String previewId) {}

    private final DslService service;
    private final int maxBytes;

    DslAdminController(DslService service, AppProperties properties) {
        this.service = service;
        this.maxBytes = (int) properties.dsl().maxSize().toBytes();
    }

    @GetMapping
    StatusView status() {
        return service.status();
    }

    @PostMapping(path = "/preview", consumes = YAML)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void submit(@RequestParam Source source, InputStream body, @AuthenticationPrincipal LoginUser user)
            throws IOException {
        if (source != Source.UPLOAD && source != Source.PASTE) {
            throw ApiException.validation("source", FieldError.INVALID_VALUE);
        }
        // 上限を1バイトでも超えたら、残りは受け取らない
        service.submit(body.readNBytes(maxBytes + 1), source, user.id());
    }

    @PostMapping("/preview/generate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void generate(@AuthenticationPrincipal LoginUser user) {
        service.generate(user.id());
    }

    @GetMapping("/preview")
    PreviewView preview() {
        return service.preview();
    }

    @DeleteMapping("/preview")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void discard(@AuthenticationPrincipal LoginUser user) {
        service.discard(user.id());
    }

    @GetMapping("/preview/download")
    ResponseEntity<byte[]> downloadPreview(@AuthenticationPrincipal LoginUser user) {
        return file(service.downloadPreview(user.id()));
    }

    @PostMapping("/apply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apply(@RequestBody ApplyRequest body, @AuthenticationPrincipal LoginUser user) {
        service.apply(body.previewId(), user.id());
    }

    @GetMapping("/revisions")
    List<RevisionView> history() {
        return service.history();
    }

    @PostMapping("/revisions/{id}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void restore(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.restore(id, user.id());
    }

    @GetMapping("/revisions/{id}/download")
    ResponseEntity<byte[]> downloadRevision(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        return file(service.downloadRevision(id, user.id()));
    }

    private static ResponseEntity<byte[]> file(Download download) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(YAML))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(download.fileName())
                                .build()
                                .toString())
                .body(download.content());
    }
}
