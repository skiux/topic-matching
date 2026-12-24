package com.topicmatching.auth;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.person.PersonService;

import lombok.RequiredArgsConstructor;

/** Login and logout are handled by the security filter chain, see {@link SecurityConfig}. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
class AuthController {

    private final PersonService personService;

    @GetMapping("/me")
    CurrentUserResponse me(@AuthenticationPrincipal CurrentUser user) {
        return CurrentUserResponse.of(user, personService.getName(user.getId()));
    }
}
