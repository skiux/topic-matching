package com.topicmatching.common.table;

import java.util.Map;

/**
 * A row of an uploaded table.
 *
 * @param number the row number as Excel shows it; the header is row 1
 * @param cells  the trimmed texts by column, without the columns that nobody asked for
 */
public record TableRow(int number, Map<String, String> cells) {

    /** Empty if the cell is blank or the file does not have this optional column. */
    public String get(String column) {
        return cells.getOrDefault(column, "");
    }
}
