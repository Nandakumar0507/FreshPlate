package com.example.executorchllamademo.food

import android.content.Context

data class UsdaFoodCandidate(
    val fdcId: Long,
    val description: String
)

/**
 * Searches USDA food descriptions locally.
 * Results are suggestions, not confirmed nutrition matches.
 */
class UsdaFoodSearch(context: Context) {

    private val database = UsdaDatabase(context.applicationContext)

    fun search(query: String, limit: Int = 5): List<UsdaFoodCandidate> {
        val words = query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }

        if (words.isEmpty()) return emptyList()

        val whereClause = words.joinToString(" AND ") {
            "LOWER(description) LIKE ?"
        }
        val arguments = words.map { "%$it%" }.toTypedArray()

        val candidates = mutableListOf<UsdaFoodCandidate>()

        database.openReadOnly().use { db ->
            db.rawQuery(
                """
                SELECT fdc_id, description
                FROM foods
                WHERE $whereClause
                ORDER BY LENGTH(description), description
                LIMIT ?
                """.trimIndent(),
                arguments.plus(limit.coerceIn(1, 50).toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    candidates.add(
                        UsdaFoodCandidate(
                            fdcId = cursor.getLong(0),
                            description = cursor.getString(1)
                        )
                    )
                }
            }
        }

        return candidates
    }
}
