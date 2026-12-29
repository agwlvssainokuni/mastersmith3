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
package cherry.mastersmith.audit;

/** 監査の種類（COM-032）。 */
public enum AuditType {
    LOGIN,
    LOGOUT,
    ACCOUNT_LOCKED,
    TOKEN_REUSED,
    ACCESS_DENIED,

    INVITATION_ISSUED,
    INVITATION_RESENT,
    INVITATION_CANCELLED,
    REGISTRATION_COMPLETED,
    USER_UPDATED,
    ADMIN_GRANTED,
    ADMIN_REVOKED,
    USER_SUSPENDED,
    USER_RESUMED,
    LOGIN_FAILURES_RESET,
    PASSWORD_CHANGED,
    PASSWORD_RESET,

    DSL_GENERATED,
    DSL_SUBMITTED,
    DSL_REJECTED,
    DSL_PREVIEW_DISCARDED,
    DSL_APPLIED,
    DSL_EXPORTED,

    GROUP_CREATED,
    GROUP_RENAMED,
    GROUP_DELETED,
    GROUP_MEMBER_ADDED,
    GROUP_MEMBER_REMOVED,
    ROLE_CREATED,
    ROLE_RENAMED,
    ROLE_DELETED,
    ROLE_ASSIGNED,
    ROLE_UNASSIGNED,
    ROLE_PERMISSION_CHANGED,
    ROLES_EXPORTED,
    ROLES_IMPORTED,
    WORK_ROLE_SWITCHED,

    RECORDS_APPLIED,
    RECORDS_EXPORTED,
    BULK_DATA_READ,

    APPEARANCE_CHANGED
}
