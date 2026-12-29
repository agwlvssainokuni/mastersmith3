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
package cherry.mastersmith.auditview;

import cherry.mastersmith.auditview.AuditViewService.AuditDetail;
import cherry.mastersmith.auditview.AuditViewService.AuditRow;
import cherry.mastersmith.auditview.AuditViewService.Filter;
import cherry.mastersmith.auditview.AuditViewService.Options;
import cherry.mastersmith.common.web.PageView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 監査の API（管理者だけ）。 */
@RestController
@RequestMapping("/api/admin/audit")
class AuditAdminController {

    private final AuditViewService service;

    AuditAdminController(AuditViewService service) {
        this.service = service;
    }

    @PostMapping("/search")
    PageView<AuditRow> search(@RequestBody Filter body) {
        return service.search(body);
    }

    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @GetMapping("/{id}")
    AuditDetail get(@PathVariable long id) {
        return service.get(id);
    }
}
