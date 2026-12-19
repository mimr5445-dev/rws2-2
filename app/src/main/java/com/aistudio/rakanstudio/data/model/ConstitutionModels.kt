package com.aistudio.rakanstudio.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ConstitutionPart(
    val slug: String,
    val sortOrder: Int,
    val title: String,
    val subtitle: String,
)

@Serializable
data class ConstitutionCheck(
    val key: String,
    val sortOrder: Int,
    val label: String,
    val detail: String,
)

@Serializable
data class ConstitutionLedgerSeed(
    val kind: String,
    val sortOrder: Int,
    val title: String,
    val body: String,
)

@Serializable
data class HouseSuggestion(
    val code: String,
    val repo: String,
    val title: String,
    val duty: String,
)

data class ConstitutionChapter(
    val slug: String,
    val partSlug: String,
    val order: Int,
    val kicker: String,
    val title: String,
    val summary: String,
    val minutes: Int,
    val body: String,
)

data class ConstitutionRoomData(
    val version: String,
    val parts: List<ConstitutionPart>,
    val chapters: List<ConstitutionChapter>,
    val checks: List<ConstitutionCheck>,
    val ledgerSeeds: List<ConstitutionLedgerSeed>,
    val suggestions: List<HouseSuggestion>,
)
