package org.bazar.space.application.space.port.`in`.impl

import org.bazar.space.application.space.command.CreateSpaceCommand
import org.bazar.space.application.port.`in`.CreateSpaceUseCase
import org.bazar.space.application.shared.port.out.CurrentUserProvider
import org.bazar.space.application.shared.port.out.EventPublisher
import org.bazar.space.application.space.port.out.SpaceRepositoryPort
import org.bazar.space.application.userspace.port.out.UserSpaceRepositoryPort
import org.bazar.space.domain.space.Space
import org.bazar.space.domain.space.SpaceDomainEvent
import org.bazar.space.domain.userspace.SpaceMemberDomainEvent
import org.bazar.space.domain.userspace.UserSpace
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CreateSpaceUseCaseImpl(
    private val spaceRepositoryPort: SpaceRepositoryPort,
    private val userSpaceRepositoryPort: UserSpaceRepositoryPort,
    private val currentUser: CurrentUserProvider,
    private val eventPublisher: EventPublisher,
) : CreateSpaceUseCase {

    @Transactional
    override fun execute(command: CreateSpaceCommand): Space {
        val userId = currentUser.id
        val space = spaceRepositoryPort.save(Space.create(command.name))
        val spaceId = requireNotNull(space.id) { "Space id must not be null after save" }
        val owner = userSpaceRepositoryPort.save(UserSpace.createOwner(spaceId, userId))
        eventPublisher.publish(
            SpaceDomainEvent.Created(
                spaceId = spaceId,
                updatedAt = space.updatedAt,
                createdByUserId = userId,
                name = space.name,
                avatarUrl = null
            )
        )
        eventPublisher.publish(
            SpaceMemberDomainEvent.Added(
                spaceId = spaceId,
                userId = owner.userId,
                updatedAt = owner.updatedAt,
                addedByUserId = userId
            )
        )
        return space
    }
}
