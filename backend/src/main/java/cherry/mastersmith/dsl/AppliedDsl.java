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

import cherry.mastersmith.common.error.ApiException;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 適用中の DSL（DSL-032）。
 *
 * <p>適用中の版の番号を、使うたびに内部DB で確かめ、変わっていれば読み直す。適用は、次の要求から効く（ROL-013）。
 */
@Component
public class AppliedDsl implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AppliedDsl.class);

    /**
     * 適用中の版。
     *
     * @param model 読めなければ null
     */
    public record Applied(long revisionId, DslModel model, int droppedMenuItems) {}

    private final DslRevisionRepository repository;
    private final DslReader reader;
    private final TransactionTemplate readOnly;
    private volatile Applied loaded;

    AppliedDsl(DslRevisionRepository repository, DslReader reader, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.reader = reader;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    /** 起動時に読んでおき、読めなければ、そのことをログに出す。 */
    @Override
    public void run(ApplicationArguments args) {
        latest();
    }

    /** 適用した版。1度も適用していなければ空。読めない版でも返す */
    Optional<Applied> latest() {
        Long id = repository.findAppliedId().orElse(null);
        if (id == null) {
            return Optional.empty();
        }
        Applied current = loaded;
        return Optional.of(current != null && current.revisionId() == id ? current : load(id));
    }

    private synchronized Applied load(long id) {
        if (loaded == null || loaded.revisionId() != id) {
            byte[] content = readOnly.execute(_ -> repository
                    .findApplied(id)
                    .orElseThrow(ApiException::notFound)
                    .content());
            loaded = read(id, content);
        }
        return loaded;
    }

    private Applied read(long id, byte[] content) {
        try {
            DslReader.Dsl dsl = reader.readApplied(content);
            if (dsl.droppedMenuItems() > 0) {
                log.warn("適用中の DSL（版 {}）の、深すぎるメニューの項目を {} 件落として読みました", id, dsl.droppedMenuItems());
            }
            return new Applied(id, dsl.model(), dsl.droppedMenuItems());
        } catch (DslReader.InvalidException e) {
            log.error(
                    "適用中の DSL（版 {}）を読めないため、適用中の DSL が無いものとして動きます: {}",
                    id,
                    e.errors().stream().map(DslError::kind).distinct().toList());
            return new Applied(id, null, 0);
        }
    }

    /** 使える適用中の DSL */
    public Optional<Applied> current() {
        return latest().filter(applied -> applied.model() != null);
    }

    /** @throws ApiException 使える DSL が無いとき */
    public Applied require() {
        return current().orElseThrow(() -> ApiException.conflict("DSL_NOT_APPLIED"));
    }
}
