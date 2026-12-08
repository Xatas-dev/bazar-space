package org.bazar.space.domain.space

import org.bazar.space.domain.shared.DateTimeHelper
import java.time.Instant
import java.util.UUID

data class SpaceAvatar(
    val spaceId: Long,
    val fileId: UUID,
    val status: SpaceAvatarStatus,
    val isActive: Boolean,
    val errorReason: String? = null,
    val createdAt: Instant = DateTimeHelper.now(),
    val updatedAt: Instant = DateTimeHelper.now(),
    val url: String? = null,
    val id: Long? = null
) {

    /** Upload succeeded: the avatar becomes the space's active one. */
    fun activate(url: String): SpaceAvatar = copy(
        status = SpaceAvatarStatus.SUCCESS,
        isActive = true,
        url = url,
        updatedAt = DateTimeHelper.now()
    )

    /** Upload failed: the avatar stays inactive and keeps the reason. */
    fun reject(errorReason: String): SpaceAvatar = copy(
        status = SpaceAvatarStatus.ERROR,
        errorReason = errorReason,
        updatedAt = DateTimeHelper.now()
    )

    /** Replaced by a newer active avatar. */
    fun deactivate(): SpaceAvatar = copy(
        isActive = false,
        updatedAt = DateTimeHelper.now()
    )

    companion object {
        fun createAvatarForSpace(spaceId: Long, fileId: UUID) =
            SpaceAvatar(spaceId, fileId, SpaceAvatarStatus.PENDING, isActive = false)
    }
}