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

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 外観の設定（UI-020）。 */
@Service
public class AppearanceService {

    private final AppearanceRepository repository;
    private final AuditService audit;

    AppearanceService(AppearanceRepository repository, AuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    private AppearanceRow row() {
        return repository.findById(AppearanceRow.ONLY).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Appearance get() {
        return row().value();
    }

    @Transactional
    Appearance change(Appearance after, long actorUserId) {
        List<FieldError> errors = new ArrayList<>();
        if (after.brand() == null) {
            errors.add(new FieldError("brand", FieldError.REQUIRED));
        }
        if (after.fontFamily() == null) {
            errors.add(new FieldError("fontFamily", FieldError.REQUIRED));
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        AppearanceRow row = row();
        Appearance before = row.value();
        if (!before.equals(after)) {
            row.set(after);
            audit.success(AuditEntry.of(AuditType.APPEARANCE_CHANGED, actorUserId)
                    .with("before", before)
                    .with("after", after));
        }
        return after;
    }
}
