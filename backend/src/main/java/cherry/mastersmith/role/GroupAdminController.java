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

import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.role.GroupService.GroupView;
import cherry.mastersmith.role.GroupService.MemberView;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** グループの API（管理者だけ）。 */
@RestController
@RequestMapping("/api/admin/groups")
class GroupAdminController {

    record NameRequest(String name) {}

    record MembersRequest(List<Long> userIds) {}

    private final GroupService service;

    GroupAdminController(GroupService service) {
        this.service = service;
    }

    @GetMapping
    List<GroupView> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void create(@RequestBody NameRequest body, @AuthenticationPrincipal LoginUser user) {
        service.create(body.name(), user.id());
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rename(@PathVariable long id, @RequestBody NameRequest body, @AuthenticationPrincipal LoginUser user) {
        service.rename(id, body.name(), user.id());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        service.delete(id, user.id());
    }

    @GetMapping("/{id}/members")
    List<MemberView> members(@PathVariable long id) {
        return service.members(id);
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addMembers(@PathVariable long id, @RequestBody MembersRequest body, @AuthenticationPrincipal LoginUser user) {
        service.addMembers(id, body.userIds() == null ? List.of() : body.userIds(), user.id());
    }

    @DeleteMapping("/{id}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable long id, @PathVariable long userId, @AuthenticationPrincipal LoginUser user) {
        service.removeMember(id, userId, user.id());
    }
}
