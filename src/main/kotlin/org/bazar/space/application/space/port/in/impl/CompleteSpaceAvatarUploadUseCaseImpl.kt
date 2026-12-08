package org.bazar.space.application.space.port.`in`.impl

import io.github.oshai.kotlinlogging.KotlinLogging
import org.bazar.space.application.shared.port.out.EventPublisher
import org.bazar.space.application.space.command.AvatarUploadStatus
import org.bazar.space.application.space.command.AvatarUploadValidationError
import org.bazar.space.application.space.command.CompleteSpaceAvatarUploadCommand
import org.bazar.space.application.space.port.`in`.CompleteSpaceAvatarUploadUseCase
import org.bazar.space.application.space.port.out.SpaceAvatarRepositoryPort
import org.bazar.space.application.space.port.out.SpaceRepositoryPort
import org.bazar.space.application.space.port.out.files.CompleteUploadRequest
import org.bazar.space.application.space.port.out.files.FileStoragePort
import org.bazar.space.domain.exception.SpaceAvatarNotFoundException
import org.bazar.space.domain.exception.SpaceNotFoundException
import org.bazar.space.domain.space.SpaceAvatar
import org.bazar.space.domain.space.SpaceAvatarStatus
import org.bazar.space.domain.space.SpaceDomainEvent
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CompleteSpaceAvatarUploadUseCaseImpl(
    private val fileStoragePort: FileStoragePort,
    private val spaceAvatarRepositoryPort: SpaceAvatarRepositoryPort,
    private val spaceRepositoryPort: SpaceRepositoryPort,
    private val eventPublisher: EventPublisher
) : CompleteSpaceAvatarUploadUseCase {

    private val logger = KotlinLogging.logger {}

    @Transactional
    override fun execute(command: CompleteSpaceAvatarUploadCommand) {
        logger.info { "Received file command: $command" }
        val avatar = spaceAvatarRepositoryPort.findByFileId(command.fileId)
            ?: throw SpaceAvatarNotFoundException(command.fileId)

        if (avatar.status != SpaceAvatarStatus.PENDING) return

        when (command.status) {
            AvatarUploadStatus.UPLOADED -> activate(avatar)
            else -> reject(avatar, command.validationErrors)
        }
    }

    private fun activate(avatar: SpaceAvatar) {
        logger.info { "Activating avatar: $avatar" }
        val space = spaceRepositoryPort.findById(avatar.spaceId)
            ?: throw SpaceNotFoundException(avatar.spaceId)
        val url = fileStoragePort.getDownloadLink(CompleteUploadRequest(avatar.fileId)).url

        spaceAvatarRepositoryPort.findActiveBySpaceId(avatar.spaceId)
            ?.let {
                logger.info { "Deactivating previous avatar: $it" }
                spaceAvatarRepositoryPort.update(it.deactivate())
            }
        spaceAvatarRepositoryPort.update(avatar.activate(url))

        val updatedSpace = spaceRepositoryPort.save(space.markUpdated())
        eventPublisher.publish(
            SpaceDomainEvent.Updated(
                spaceId = avatar.spaceId,
                updatedAt = updatedSpace.updatedAt,
                name = updatedSpace.name,
                avatarUrl = url
            )
        )
    }

    private fun reject(avatar: SpaceAvatar, errors: List<AvatarUploadValidationError>?) {
        logger.info { "Rejecting avatar: $avatar" }
        spaceAvatarRepositoryPort.update(avatar.reject(errors.toReason()))
    }

    private fun List<AvatarUploadValidationError>?.toReason(): String =
        if (isNullOrEmpty()) "Upload failed without details"
        else joinToString("; ") { "${it.code}: ${it.description}" }
}
