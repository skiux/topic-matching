package com.topicmatching.person;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import com.topicmatching.common.table.TableErrors;
import com.topicmatching.common.table.TableRow;

import lombok.RequiredArgsConstructor;

/** The column of an import file with the student or staff numbers, which are also the user names. */
@RequiredArgsConstructor
class NumberColumn {

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_-]{1,50}");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private final String name;
    private final TableErrors errors;
    private final Map<String, Integer> rows = new HashMap<>();

    /** Reports a number that is missing, invalid or repeated in the file, and returns false. */
    boolean check(TableRow row) {
        String number = row.get(name);
        if (!VALID.matcher(number).matches()) {
            errors.add(row, name, number.isEmpty() ? "不能为空" : "只能包含字母、数字、“-”和“_”，最多 50 个字符");
            return false;
        }
        Integer first = rows.putIfAbsent(key(number), row.number());
        if (first != null) {
            errors.add(row, name, "与第 " + first + " 行重复");
        }
        return first == null;
    }

    /** The valid numbers. Others cannot be in the database, and a very long text would only burden the query. */
    static List<String> of(List<TableRow> rows, String name) {
        return rows.stream().map(row -> row.get(name)).filter(VALID.asMatchPredicate()).distinct().toList();
    }

    /**
     * Numbers and names that the database regards as equal have the same key: its unique keys ignore case, accents
     * and the difference between full-width and half-width characters.
     */
    static String key(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD);
        return MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
