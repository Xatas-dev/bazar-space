package org.bazar.space.domain.space

import org.bazar.space.domain.shared.DateTimeHelper
import org.bazar.space.domain.shared.RandomGenerator
import java.time.Instant

data class Space(
    val id: Long? = null,
    val name: String,
    val joinCode: String,
    val createdAt: Instant = DateTimeHelper.now(),
    val updatedAt: Instant = DateTimeHelper.now()
) {

    fun rename(newName: String): Space = copy(name = validatedName(newName), updatedAt = DateTimeHelper.now())

    fun markUpdated(): Space = copy(updatedAt = DateTimeHelper.now())

    companion object {
        private const val JOIN_CODE_BYTES = 16

        fun create(name: String): Space {
            val now = DateTimeHelper.now()
            return Space(
                name = validatedName(name),
                joinCode = RandomGenerator.urlSafeToken(JOIN_CODE_BYTES),
                createdAt = now,
                updatedAt = now
            )
        }

        private fun validatedName(name: String): String {
            val trimmed = name.trim()
            require(trimmed.isNotBlank()) { "Space name must not be blank" }
            require(trimmed.length <= 255) { "Space name must not exceed 255 characters" }
            return trimmed
        }
    }
}
