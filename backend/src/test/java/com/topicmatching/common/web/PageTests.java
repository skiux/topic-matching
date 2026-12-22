package com.topicmatching.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.common.error.GlobalExceptionHandler;

import jakarta.validation.Valid;

class PageTests {

    private final MockMvcTester mvc = MockMvcTester.of(List.of(new NumberController()),
            builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());

    @ParameterizedTest(name = "{0}")
    @CsvSource({"/numbers, 0, 20", "/numbers?page=3, 40, 20", "/numbers?page=2&size=100, 100, 100",
            "/numbers?page=2147483647&size=100, 214748364600, 100"})
    @DisplayName("页码从 1 起，默认第 1 页、每页 20 条")
    void validPage(String uri, long offset, int size) {
        assertThat(mvc.get().uri(uri)).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"items\": [\"%d\", \"%d\"], \"total\": 1000}".formatted(offset, size));
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"page, 0", "page, a", "size, 0", "size, 101"})
    @DisplayName("页码小于 1、每页条数不在 1–100 或不是数字：400，errors 指出参数")
    void invalidPage(String parameter, String value) {
        assertThat(mvc.get().uri("/numbers").param(parameter, value)).hasStatus(400).bodyJson()
                .extractingPath("$.errors[0].field").isEqualTo(parameter);
    }

    @Test
    @DisplayName("Mapper 的 SQL 可以使用 #{page.offset}")
    void offsetIsReadableForMyBatis() {
        assertThat(SystemMetaObject.forObject(new PageQuery(3, 10)).getValue("offset")).isEqualTo(20L);
    }

    @RestController
    static class NumberController {

        /** Returns the offset and the size it was called with. */
        @GetMapping("/numbers")
        PageResult<String> list(@Valid PageQuery page) {
            return new PageResult<>(List.of(page.offset(), (long) page.size()), 1000).map(String::valueOf);
        }
    }
}
