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

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.dsl.DslComparison.SchemaDiff;
import cherry.mastersmith.dsl.DslComparison.Summary;
import cherry.mastersmith.dsl.DslComparison.Warning;
import cherry.mastersmith.dsl.DslComparison.WarningKind;
import cherry.mastersmith.dsl.DslReader.InvalidException;
import cherry.mastersmith.dsl.DslRevision.Source;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.schema.SchemaReader;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** DSL の管理（DSL-030〜032）。 */
@Service
class DslService {

    private static final int MAX_ERRORS = 100;

    /** 見るだけのときは、ほかの処理が終わるのを少し待つ */
    private static final Duration PREVIEW_WAIT = Duration.ofSeconds(10);

    enum State {
        NOT_APPLIED,
        APPLIED,
        /** 適用した版はあるが、読めない */
        UNREADABLE
    }

    /** @param previewId プレビューだけが持つ @param appliedBy 適用した版だけが持つ */
    record RevisionView(
            long id,
            String previewId,
            Source source,
            String hash,
            String submittedBy,
            Instant submittedAt,
            String appliedBy,
            Instant appliedAt) {}

    record StatusView(
            State state, RevisionView applied, RevisionView preview, int droppedMenuItems, boolean targetConfigured) {}

    record WarningView(WarningKind kind, String path, String message) {}

    record PreviewView(
            RevisionView preview,
            Summary summary,
            boolean applied,
            List<SchemaDiff> diff,
            List<WarningView> warnings) {}

    /** 画面に出す誤り */
    record ErrorView(DslError.Kind kind, Integer line, Integer column, String path, String message) {}

    record Download(String fileName, byte[] content) {}

    /** 検証と生成は重いため、アプリ全体で同時に1つだけ行う */
    private final ReentrantLock heavy = new ReentrantLock();

    private final DslRevisionRepository repository;
    private final DslReader reader;
    private final AppliedDsl applied;
    private final SchemaReader schemaReader;
    private final TargetDatabase database;
    private final UserRepository users;
    private final AuditService audit;
    private final MessageSource messages;
    private final TransactionTemplate transaction;
    private final AppProperties.Dsl properties;
    private final Clock clock;

    DslService(
            DslRevisionRepository repository,
            DslReader reader,
            AppliedDsl applied,
            SchemaReader schemaReader,
            TargetDatabase database,
            UserRepository users,
            AuditService audit,
            MessageSource messages,
            PlatformTransactionManager transactionManager,
            AppProperties properties,
            Clock clock) {
        this.repository = repository;
        this.reader = reader;
        this.applied = applied;
        this.schemaReader = schemaReader;
        this.database = database;
        this.users = users;
        this.audit = audit;
        this.messages = messages;
        this.transaction = new TransactionTemplate(transactionManager);
        this.properties = properties.dsl();
        this.clock = clock;
    }

    // ---- 見る

    @Transactional(readOnly = true)
    StatusView status() {
        Optional<AppliedDsl.Applied> latest = applied.latest();
        State state = latest.map(found -> found.model() == null ? State.UNREADABLE : State.APPLIED)
                .orElse(State.NOT_APPLIED);
        DslRevision revision =
                latest.flatMap(found -> repository.findById(found.revisionId())).orElse(null);
        DslRevision preview = repository.findPreview().orElse(null);
        Map<Long, String> names = names(Stream.of(Optional.ofNullable(revision), Optional.ofNullable(preview))
                .flatMap(Optional::stream)
                .toList());
        return new StatusView(
                state,
                revision == null ? null : view(revision, names),
                preview == null ? null : view(preview, names),
                latest.map(AppliedDsl.Applied::droppedMenuItems).orElse(0),
                database.isConfigured());
    }

    @Transactional(readOnly = true)
    List<RevisionView> history() {
        List<DslRevision> history = repository.findHistory();
        Map<Long, String> names = names(history);
        return history.stream().map(revision -> view(revision, names)).toList();
    }

    private Map<Long, String> names(List<DslRevision> revisions) {
        List<Long> ids = revisions.stream()
                .flatMap(revision -> Stream.of(revision.getSubmittedBy(), revision.getAppliedBy()))
                .filter(id -> id != null)
                .distinct()
                .toList();
        return users.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getDisplayName, (a, _) -> a));
    }

    private static RevisionView view(DslRevision revision, Map<Long, String> names) {
        boolean preview = revision.getAppliedAt() == null;
        return new RevisionView(
                revision.getId(),
                preview ? revision.getPreviewId() : null,
                revision.getSource(),
                revision.getHash(),
                names.get(revision.getSubmittedBy()),
                revision.getSubmittedAt(),
                preview ? null : names.get(revision.getAppliedBy()),
                revision.getAppliedAt());
    }

    /** プレビューの要約・差・警告（DSL-031）。対象DB を読む間は、内部DB の接続を持たない。 */
    PreviewView preview() {
        record Loaded(RevisionView view, byte[] content) {}
        Loaded loaded = transaction.execute(_ -> {
            DslRevision revision = requirePreview();
            return new Loaded(view(revision, names(List.of(revision))), revision.content());
        });
        return exclusively(PREVIEW_WAIT, () -> {
            DslModel model = parse(loaded.content()).model();
            DslModel current = applied.current().map(AppliedDsl.Applied::model).orElse(null);
            List<WarningView> warnings = warnings(model).stream()
                    .map(warning -> new WarningView(
                            warning.kind(),
                            warning.path(),
                            text("dsl.warning." + warning.kind().name().toLowerCase(Locale.ROOT), warning.arguments())))
                    .toList();
            return new PreviewView(
                    loaded.view(),
                    DslComparison.summarize(model),
                    current != null,
                    DslComparison.diff(current, model),
                    warnings);
        });
    }

    private List<Warning> warnings(DslModel model) {
        if (!database.isConfigured()) {
            return List.of(Warning.of(WarningKind.TARGET_UNCONFIGURED, null));
        }
        try {
            return DslComparison.warnings(model, schemaReader.read());
        } catch (ApiException e) {
            return List.of(Warning.of(WarningKind.TARGET_UNAVAILABLE, null));
        }
    }

    private DslRevision requirePreview() {
        return repository.findPreview().orElseThrow(ApiException::notFound);
    }

    // ---- プレビューに置く

    void submit(byte[] content, Source source, long userId) {
        exclusively(() -> put(content, source, AuditType.DSL_SUBMITTED, userId));
    }

    void generate(long userId) {
        exclusively(() -> audit.recordFailure(AuditEntry.of(AuditType.DSL_GENERATED, userId), () -> {
            byte[] content = DslGenerator.generate(schemaReader.read());
            put(content, Source.GENERATED, AuditType.DSL_GENERATED, userId);
        }));
    }

    void restore(long revisionId, long userId) {
        byte[] content = transaction.execute(_ -> repository
                .findApplied(revisionId)
                .orElseThrow(ApiException::notFound)
                .content());
        exclusively(() -> put(content, Source.RESTORE, AuditType.DSL_SUBMITTED, userId));
    }

    private void put(byte[] content, Source source, AuditType type, long userId) {
        String hash;
        try {
            hash = reader.read(content).hash();
        } catch (InvalidException e) {
            audit.failure(
                    AuditEntry.of(AuditType.DSL_REJECTED, userId)
                            .with("source", source)
                            .with("hash", DslReader.hash(content)),
                    e.errors().getFirst().kind().name());
            throw invalid(e);
        }
        transaction.executeWithoutResult(_ -> {
            repository.findPreview().ifPresent(repository::delete);
            // 一意制約を空けてから、新しいプレビューを入れる
            repository.flush();
            repository.save(new DslRevision(source, hash, content, userId, clock.instant()));
            audit.success(AuditEntry.of(type, userId).with("source", source).with("hash", hash));
        });
    }

    private DslReader.Dsl parse(byte[] content) {
        try {
            return reader.read(content);
        } catch (InvalidException e) {
            throw invalid(e);
        }
    }

    private ApiException invalid(InvalidException e) {
        List<ErrorView> errors = e.errors().stream()
                .limit(MAX_ERRORS)
                .map(error -> new ErrorView(
                        error.kind(),
                        error.line(),
                        error.column(),
                        error.path(),
                        text(error.messageKey(), error.arguments())))
                .toList();
        return new ApiException(
                ErrorCode.DSL_INVALID,
                List.of(),
                Map.of("errors", errors, "errorCount", e.errors().size()),
                null);
    }

    private String text(String key, List<String> arguments) {
        return messages.getMessage(key, arguments.toArray(), LocaleContextHolder.getLocale());
    }

    void discard(long userId) {
        transaction.executeWithoutResult(_ -> {
            DslRevision preview = requirePreview();
            repository.delete(preview);
            audit.success(AuditEntry.of(AuditType.DSL_PREVIEW_DISCARDED, userId)
                    .with("source", preview.getSource())
                    .with("hash", preview.getHash()));
        });
    }

    // ---- 適用

    /** 見ていたプレビューを適用する。置き換わっていれば止める。 */
    void apply(String previewId, long userId) {
        exclusively(() -> {
            byte[] content = transaction.execute(_ -> requireSame(previewId).content());
            // 置いた後に、大きさの上限などの設定が変わっていることがある。読めないものは適用しない
            parse(content);
            transaction.executeWithoutResult(_ -> {
                DslRevision preview = requireSame(previewId);
                AuditEntry entry = AuditEntry.of(AuditType.DSL_APPLIED, userId)
                        .with("source", preview.getSource())
                        .with("hash", preview.getHash());
                if (repository.apply(previewId, userId, clock.instant()) != 1) {
                    throw new ApiException(ErrorCode.REVISION_CHANGED);
                }
                List<DslRevision> history = repository.findHistory();
                if (history.size() > properties.historyLimit()) {
                    repository.deleteAll(history.subList(properties.historyLimit(), history.size()));
                }
                audit.success(entry);
            });
        });
    }

    private DslRevision requireSame(String previewId) {
        return repository
                .findPreview()
                .filter(preview -> preview.getPreviewId().equals(previewId))
                .orElseThrow(() -> new ApiException(ErrorCode.REVISION_CHANGED));
    }

    // ---- 取り出す

    @Transactional
    public Download downloadPreview(long userId) {
        return download(requirePreview(), "dsl-preview.yaml", userId);
    }

    @Transactional
    public Download downloadRevision(long revisionId, long userId) {
        return download(
                repository.findApplied(revisionId).orElseThrow(ApiException::notFound),
                "dsl-" + revisionId + ".yaml",
                userId);
    }

    private Download download(DslRevision revision, String fileName, long userId) {
        audit.success(AuditEntry.of(AuditType.DSL_EXPORTED, userId)
                .with("source", revision.getSource())
                .with("hash", revision.getHash()));
        return new Download(fileName, revision.content());
    }

    // ----

    private void exclusively(Runnable work) {
        exclusively(Duration.ZERO, () -> {
            work.run();
            return null;
        });
    }

    private <T> T exclusively(Duration wait, Supplier<T> work) {
        try {
            if (!heavy.tryLock(wait.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ApiException(ErrorCode.DSL_BUSY);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.DSL_BUSY, e);
        }
        try {
            return work.get();
        } finally {
            heavy.unlock();
        }
    }
}
