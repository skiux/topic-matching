package com.topicmatching.person;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.table.TableRow;
import com.topicmatching.user.NewAccount;
import com.topicmatching.user.UserService;

import lombok.RequiredArgsConstructor;

/** Imports people and creates their accounts (FR-15). */
@RestController
@RequestMapping(path = "/api/admin/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
@RequiredArgsConstructor
class AdminImportController {

    private final PersonImportService importService;
    private final UserService userService;

    @PostMapping("/students")
    ImportResponse importStudents(@AuthenticationPrincipal CurrentUser admin, @RequestParam MultipartFile file) {
        List<TableRow> rows = PersonImportService.readStudents(file);
        List<NewAccount> accounts = userService.generateAccounts(importService.listNewStudents(rows));
        return importService.saveStudents(rows, accounts, admin.getId());
    }

    @PostMapping("/teachers")
    ImportResponse importTeachers(@AuthenticationPrincipal CurrentUser admin, @RequestParam MultipartFile file) {
        List<TableRow> rows = PersonImportService.readTeachers(file);
        List<NewAccount> accounts = userService.generateAccounts(importService.listNewTeachers(rows));
        return importService.saveTeachers(rows, accounts, admin.getId());
    }
}
