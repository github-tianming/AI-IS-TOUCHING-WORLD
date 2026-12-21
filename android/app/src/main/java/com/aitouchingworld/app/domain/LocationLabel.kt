package com.aitouchingworld.app.domain

object LocationLabel {
    fun format(
        country: String?,
        adminArea: String?,
        locality: String?,
        subLocality: String?,
        thoroughfare: String?,
        featureName: String?
    ): String? {
        val parts = listOf(country, adminArea, locality, subLocality, thoroughfare, featureName)
            .mapNotNull { it?.trim()?.takeIf { part -> part.isNotEmpty() } }
            .distinct()
        return parts.joinToString(" ").ifBlank { null }
    }
}
