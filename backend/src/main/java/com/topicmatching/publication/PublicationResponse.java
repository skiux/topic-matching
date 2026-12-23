package com.topicmatching.publication;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * @param allocationRuns how often the allocation has been frozen, more than once if a plan was voided; null for the
 *                       results of a round
 * @param admissions     in the order of the student numbers
 */
record PublicationResponse(PublicationSummaryResponse publication, @Nullable Integer allocationRuns,
        List<PublishedAdmissionResponse> admissions) {
}
