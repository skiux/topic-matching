package com.topicmatching.publication;

import java.util.List;

/** @param admissions in the order of the student numbers */
record PublicationResponse(PublicationSummaryResponse publication, List<PublishedAdmissionResponse> admissions) {
}
