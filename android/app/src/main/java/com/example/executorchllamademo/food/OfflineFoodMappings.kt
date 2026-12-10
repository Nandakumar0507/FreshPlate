package com.example.executorchllamademo.food

/**
 * Curated references to USDA foods.
 *
 * Serving sizes are assumptions, not measurements from photographs.
 * These mappings are reference-food approximations, not exact recipe matches.
 */
data class OfflineFoodMapping(
    val fdcId: Long,
    val servingGrams: Int,
    val referenceDescription: String
)

object OfflineFoodMappings {

    private val mappings = mapOf(
        "pizza" to OfflineFoodMapping(
            172041L, 150, "Cheese pizza, pan crust"
        ),
        "hamburger" to OfflineFoodMapping(
            170717L, 110, "McDonald's hamburger"
        ),
        "omelette" to OfflineFoodMapping(
            172185L, 120, "Egg, whole, cooked, omelet"
        ),
        "omelet" to OfflineFoodMapping(
            172185L, 120, "Egg, whole, cooked, omelet"
        ),
        "ice cream" to OfflineFoodMapping(
            167575L, 100, "Vanilla ice cream"
        )
    )

    fun find(foodName: String): OfflineFoodMapping? {
        val normalized = foodName.trim()
            .lowercase(java.util.Locale.ROOT)
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")

        return mappings[normalized]
    }
}
