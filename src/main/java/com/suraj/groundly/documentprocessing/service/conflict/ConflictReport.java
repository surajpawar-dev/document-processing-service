package com.suraj.groundly.documentprocessing.service.conflict;

import java.util.List;

/**
 * What a search for disagreements found.
 *
 * @param documentsChecked how many documents were compared
 * @param sentencesChecked how many of their sentences were compared
 * @param limited whether some documents or passages were left out to keep the search quick
 */
public record ConflictReport(
        List<Conflict> conflicts, int documentsChecked, int sentencesChecked, boolean limited) {}
