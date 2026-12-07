package org.bazar.space.application.userspace.port.`in`.impl

import org.bazar.space.application.shared.buildAuthorizationCheck
import org.bazar.space.application.shared.port.out.Authorizer
import org.bazar.space.application.shared.port.out.CurrentUserProvider
import org.bazar.space.application.shared.port.out.EventPublisher
import org.bazar.space.application.userspace.command.AddUserToSpaceCommand
import org.bazar.space.application.userspace.port.`in`.AddUserToSpaceUseCase
import org.bazar.space.application.userspace.port.out.UserSpaceRepositoryPort
import org.bazar.space.domain.auth.Permission
import org.bazar.space.domain.userspace.SpaceMemberDomainEvent
import org.bazar.space.domain.userspace.UserSpace
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AddUserToSpaceUseCaseImpl(
    private val userSpaceRepositoryPort: UserSpaceRepositoryPort,
    private val authorizer: Authorizer,
    private val eventPublisher: EventPublisher,
    private val currentUserProvider: CurrentUserProvider
) : AddUserToSpaceUseCase {

    @Transactional
    override fun execute(command: AddUserToSpaceCommand) {
        authorizer.authorizeOrThrow(buildAuthorizationCheck(command.spaceId, Permission.SPACE_USER_ADD))
        val savedUser = userSpaceRepositoryPort.save(UserSpace.createMember(command.spaceId, command.userToAddId))
        eventPublisher.publish(
            SpaceMemberDomainEvent.Added(
                command.spaceId,
                savedUser.userId,
                savedUser.updatedAt,
                currentUserProvider.id
            )
        )
    }
}