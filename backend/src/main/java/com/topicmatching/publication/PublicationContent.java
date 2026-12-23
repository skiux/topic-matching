package com.topicmatching.publication;

import java.util.List;

/** What a publication shows, as it is stored; only add components that older publications can do without. */
record PublicationContent(List<PublishedAdmissionResponse> admissions) {
}
