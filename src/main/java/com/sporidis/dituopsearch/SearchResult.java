package com.sporidis.dituopsearch;

import java.util.List;

public record SearchResult(List<SearchHitResult> hits, long totalHits) {}