package com.sporidis.dituopsearch;

public record SearchHitResult(
        Publication publication,
        double score,
        String snippet
) {}

