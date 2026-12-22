package com.topicmatching.reconciliation;

import java.util.Map;

/**
 * A row that breaks an invariant.
 *
 * @param check   number of the check in docs/design/database.md, section 5, for example C6
 * @param details ids and numbers only, never personal data
 */
public record Violation(String check, Map<String, Object> details) {
}
