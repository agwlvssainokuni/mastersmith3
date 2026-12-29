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

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * プレビューか、適用した版（DSL-030）。
 *
 * <p>プレビューは1件だけで、適用すると、その行が履歴になる。だから、番号の順が適用の順になる。
 */
@Entity
@Table(name = "dsl_revisions")
class DslRevision {

    enum Source {
        UPLOAD,
        PASTE,
        GENERATED,
        RESTORE
    }

    /** 1つに分ける長さ。列の長さと同じ */
    static final int PART = 100_000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 画面で見ていたプレビューと同じものを適用するための、推測できない識別 */
    @Column(nullable = false, updatable = false, length = 36)
    private String previewId;

    /** プレビューの間だけ 1。一意制約で、プレビューを1件に限る */
    private Integer singleton;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private Source source;

    @Column(nullable = false, updatable = false, length = 64)
    private String hash;

    @Column(nullable = false, updatable = false)
    private Long submittedBy;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt;

    private Long appliedBy;

    private Instant appliedAt;

    @ElementCollection
    @CollectionTable(name = "dsl_parts", joinColumns = @JoinColumn(name = "revision_id"))
    @OrderColumn(name = "part_no")
    @Column(name = "content", nullable = false, length = PART)
    private List<String> parts = new ArrayList<>();

    protected DslRevision() {}

    DslRevision(Source source, String hash, byte[] content, Long submittedBy, Instant submittedAt) {
        this.previewId = UUID.randomUUID().toString();
        this.singleton = 1;
        this.source = source;
        this.hash = hash;
        this.submittedBy = submittedBy;
        this.submittedAt = submittedAt;
        this.parts = split(new String(content, StandardCharsets.UTF_8));
    }

    /** 1つの文字を2つに割らないように分ける。 */
    static List<String> split(String text) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + PART);
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            parts.add(text.substring(start, end));
            start = end;
        }
        return parts;
    }

    byte[] content() {
        return String.join("", parts).getBytes(StandardCharsets.UTF_8);
    }

    Long getId() {
        return id;
    }

    String getPreviewId() {
        return previewId;
    }

    Source getSource() {
        return source;
    }

    String getHash() {
        return hash;
    }

    Long getSubmittedBy() {
        return submittedBy;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }

    Long getAppliedBy() {
        return appliedBy;
    }

    Instant getAppliedAt() {
        return appliedAt;
    }
}
