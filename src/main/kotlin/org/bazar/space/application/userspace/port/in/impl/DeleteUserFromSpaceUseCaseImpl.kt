package org.bazar.space.application.userspace.port.`in`.impl

import org.bazar.space.domain.shared.DateTimeHelper
import org.bazar.space.application.userspace.command.DeleteUserFromSpaceCommand
import org.bazar.space.application.port.`in`.DeleteUserFromSpaceUseCase
import org.bazar.space.domain.auth.Permission
import org.bazar.space.application.shared.port.out.Authorizer
import org.bazar.space.application.shared.port.out.AuthzManager
import org.bazar.space.application.userspace.port.out.UserSpaceRepositoryPort
import org.bazar.space.application.shared.buildAuthorizationCheck
import org.bazar.space.application.shared.port.out.CurrentUserProvider
import org.bazar.space.application.shared.port.out.EventPublisher
import org.bazar.space.domain.exception.UserNotFoundException
import org.bazar.space.domain.userspace.SpaceMemberDomainEvent
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteUserFromSpaceUseCaseImpl(
    private val userSpaceRepositoryPort: UserSpaceRepositoryPort,
    private val authorizer: Authorizer,
    private val authzManager: AuthzManager,
    private val eventPublisher: EventPublisher,
    private val currentUserProvider: CurrentUserProvider
) : DeleteUserFromSpaceUseCase {

    @Transactional
    override fun execute(command: DeleteUserFromSpaceCommand) {
        val user = userSpaceRepositoryPort.findBySpaceIdAndUserId(command.spaceId, command.userId)
            ?: throw UserNotFoundException(command.userId, command.spaceId)
        authorizer.authorizeOrThrow(
            buildAuthorizationCheck(
                command.spaceId,
                Permission.SPACE_USER_DELETE,
                user.userId.toString(),
                resourceAttributes = mapOf("is_creator" to user.creator.toString())
            )
        )

        userSpaceRepositoryPort.deleteBySpaceIdAndUserId(command.spaceId, command.userId)
        eventPublisher.publish(
            SpaceMemberDomainEvent.Removed(
                command.spaceId,
                command.userId,
                DateTimeHelper.now(),
                currentUserProvider.id
            )
        )
        authzManager.deleteUserInAuthz(command.userId, command.spaceId, user.creator)
    }

}