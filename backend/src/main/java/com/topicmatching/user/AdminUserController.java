package com.topicmatching.user;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.auth.SessionService;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The accounts (FR-15). Those of students and teachers are created by the import. */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
class AdminUserController {

    private final UserService userService;
    private final SessionService sessionService;

    @GetMapping
    PageResult<UserResponse> list(UserQuery query, @Valid PageQuery page) {
        return new PageResult<>(userService.list(query, page).stream().map(UserResponse::of).toList(),
                userService.count(query));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    NewPasswordResponse saveAdmin(@AuthenticationPrincipal CurrentUser admin,
            @Valid @RequestBody SaveAdminRequest request) {
        String password = PasswordGenerator.generate();
        // The login trims the user name as well
        SysUser user = userService.save(request.username().trim(), password, Role.ADMIN, admin.getId());
        return new NewPasswordResponse(UserResponse.of(user), password);
    }

    @PostMapping("/{id}/reset-password")
    NewPasswordResponse resetPassword(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        String password = PasswordGenerator.generate();
        SysUser user = userService.updatePassword(id, password, admin.getId());
        sessionService.endAll(user);
        return new NewPasswordResponse(UserResponse.of(user), password);
    }

    @PostMapping("/{id}/disable")
    UserResponse disable(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        SysUser user = userService.disable(id, admin.getId());
        sessionService.endAll(user);
        return UserResponse.of(user);
    }
}
