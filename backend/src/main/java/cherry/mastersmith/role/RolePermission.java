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
package cherry.mastersmith.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 権限の設定の1行（ROL-010）。対象は名前で覚え、DSL を適用し直しても続く。 */
@Entity
@Table(name = "role_permissions")
class RolePermission {

    /** 名前の長さの上限。どの対象DB の名前より長い */
    static final int MAX_NAME = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long roleId;

    @Column(nullable = false, updatable = false)
    private String schemaName;

    @Column(nullable = false, updatable = false)
    private String tableName;

    @Column(nullable = false, updatable = false)
    private String columnName;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private MainLevel mainLevel;

    private Boolean canCreate;

    private Boolean canDelete;

    protected RolePermission() {}

    RolePermission(Long roleId, Scope scope) {
        this.roleId = roleId;
        this.schemaName = scope.schema();
        this.tableName = scope.table();
        this.columnName = scope.column();
    }

    Long getId() {
        return id;
    }

    Long getRoleId() {
        return roleId;
    }

    Scope scope() {
        return new Scope(schemaName, tableName, columnName);
    }

    Setting setting() {
        return new Setting(mainLevel, canCreate, canDelete);
    }

    void set(Setting setting) {
        this.mainLevel = setting.main();
        this.canCreate = setting.create();
        this.canDelete = setting.delete();
    }
}
