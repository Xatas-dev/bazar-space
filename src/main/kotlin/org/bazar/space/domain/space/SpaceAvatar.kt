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

    fun uploadSuccess(url: String): SpaceAvatar = copy(
        status = SpaceAvatarStatus.SUCCESS,
        isActive = true,
        url = url,
        updatedAt = DateTimeHelper.now()
    )

    fun uploadFailed(errorReason: String): SpaceAvatar = copy(
        status = SpaceAvatarStatus.ERROR,
        errorReason = errorReason,
        updatedAt = DateTimeHelper.now()
    )

    fun setActive(isActive: Boolean): SpaceAvatar = copy(
        isActive = isActive,
        updatedAt = DateTimeHelper.now()
    )

    companion object {
        fun createAvatarForSpace(spaceId: Long, fileId: UUID) =
            SpaceAvatar(spaceId, fileId, SpaceAvatarStatus.PENDING, isActive = false)
    }
}