package com.topicmatching.publication;

import java.util.List;

/**
 * What a publication shows, as it is stored; only add components that older publications can do without.
 *
 * @param allocationRuns how often the allocation has been frozen; null for the results of a round
 */
record PublicationContent(List<PublishedAdmissionResponse> admissions, Integer allocationRuns) {
}
