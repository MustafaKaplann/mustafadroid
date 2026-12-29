package com.mustafadroid.app.core

import kotlinx.serialization.Serializable
import java.util.UUID

/** Tetikleyici, eylem ve kısıtların ortak biçimi. Anlamını [Catalog] içindeki tanım verir. */
@Serializable
data class Item(
    val type: String,
    val params: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
    val id: String = UUID.randomUUID().toString(),
) {
    operator fun get(key: String): String = params[key].orEmpty()
}

@Serializable
data class Macro(
    val name: String = "",
    val enabled: Boolean = true,
    val triggers: List<Item> = emptyList(),
    val actions: List<Item> = emptyList(),
    val constraints: List<Item> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
    val category: String = "",
    /** Doğruysa kısıtlardan birinin sağlanması yeter; değilse hepsi gerekir. */
    val anyConstraint: Boolean = false,
) {
    /** Aynı içerik, yeni kimlikler. */
    fun duplicate(name: String = this.name, enabled: Boolean = this.enabled): Macro {
        fun List<Item>.fresh() = map { it.copy(id = UUID.randomUUID().toString()) }
        return copy(name = name, enabled = enabled, triggers = triggers.fresh(), actions = actions.fresh(),
            constraints = constraints.fresh(), id = UUID.randomUUID().toString())
    }
}

/** Cihazda olan bir şey. [data] alanları sihirli metinde de kullanılabilir. */
data class Event(val type: String, val data: Map<String, String> = emptyMap())
