package com.topicmatching.person;

import java.util.List;

/**
 * What an import of students or teachers has done.
 *
 * @param unchanged people who were in the system with the same data
 * @param accounts  those of the created people, in the order of the file
 */
record ImportResponse(int created, int updated, int unchanged, List<NewAccountResponse> accounts) {

    static ImportResponse of(int total, int updated, List<NewAccountResponse> accounts) {
        return new ImportResponse(accounts.size(), updated, total - accounts.size() - updated, accounts);
    }
}
