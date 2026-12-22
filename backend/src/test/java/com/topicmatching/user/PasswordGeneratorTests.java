package com.topicmatching.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PasswordGeneratorTests {

    @Test
    @DisplayName("AC-52 随机密码各不相同，14 位，不含容易看错的字符")
    void generatesDifferentReadablePasswords() {
        List<String> passwords = Stream.generate(PasswordGenerator::generate).limit(1000).toList();

        assertThat(passwords).doesNotHaveDuplicates()
                .allSatisfy(password -> assertThat(password).matches("[a-z2-9]{14}").doesNotContainPattern("[ilo]"));
    }
}
