package org.bazar.space.adapter.inbound.rest

import org.assertj.core.api.Assertions.assertThat
import org.bazar.space.BaseWebTest
import org.bazar.space.model.GetUsersInSpaceResponse
import org.bazar.space.model.SimpleRoleDto
import org.bazar.space.model.UserInSpaceDto
import org.bazar.space.application.userspace.port.out.GetRoleNameDto
import org.bazar.space.application.userspace.port.out.UserPersonaDto
import org.bazar.space.adapter.outbound.client.GetRoleNamesResponse
import org.bazar.space.adapter.outbound.client.BazarAuthorizationFeignClient
import org.bazar.space.adapter.outbound.client.BazarPersonaFeignClient
import org.bazar.space.application.shared.port.out.CurrentUserProvider
import org.bazar.space.infrastructure.util.extension.toUri
import org.bazar.space.model.UserInSpaceRawDto
import org.bazar.space.utils.SpaceCreator
import org.bazar.space.utils.UserSpaceCreator
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.DisplayName
import org.mockito.Mockito.`when` as whenever
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.kotlin.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.userspace.event.SpaceMemberEventDto
import org.bazar.space.adapter.outbound.userspace.persistence.UserSpaceEntityRepository
import org.bazar.space.domain.exception.ForbiddenException
import org.bazar.space.model.AddUserToSpaceDtoRequest
import org.bazar.space.utils.repository.OutboxTestHelper
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID


class SpaceMemberControllerTest : BaseWebTest() {

    @MockitoBean
    private lateinit var bazarPersonaFeignClient: BazarPersonaFeignClient

    @MockitoBean
    private lateinit var bazarAuthorizationFeignClient: BazarAuthorizationFeignClient

    @Autowired
    private lateinit var spaceCreator: SpaceCreator

    @Autowired
    private lateinit var userSpaceCreator: UserSpaceCreator

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @MockitoBean
    private lateinit var currentUserProvider: CurrentUserProvider

    @Autowired
    private lateinit var userSpaceEntityRepository: UserSpaceEntityRepository

    @Autowired
    private lateinit var outboxTestHelper: OutboxTestHelper


    @Disabled("Turn on when authorization will send kafka events")
    @Test
    @DisplayName("Trigger GET /spaces/{spaceId}/users twice, should return expected response and call external API only once")
    fun getAllUsersEnrichedTwice_shouldReturnOkAndHitCache() {
        //given
        val spaceId = spaceCreator.create().id!!
        val randomUsers = List(5) {
            userSpaceCreator.create(spaceId)
        }
        val authenticatedUser = userSpaceCreator.create(spaceId, UUID.fromString("fd71e64e-edb2-4ecb-bc90-7f27c34e0af7"), creator = true)
        val users = randomUsers + authenticatedUser

        val mockPersonaResponse = List(6) { index ->
            UserPersonaDto(
                users[index].userId,
                "test$index",
                "test$index",
                "https://test.s3/$index"
            )
        }

        val mockAuthorizationResponse = GetRoleNamesResponse(
            List(6) { index ->
                GetRoleNameDto(
                    index.toLong(),
                    "CustomRole$index",
                    users[index].userId.toString(),
                    true
                )
            }
        )

        whenever(bazarPersonaFeignClient.getUsersByIds(anyList())).thenReturn(mockPersonaResponse)
        whenever(bazarAuthorizationFeignClient.getRoleNames(anyLong(), anyList())).thenReturn(mockAuthorizationResponse)

        //when
        mockMvc.get("/spaces/$spaceId/users")

        val actualResponse = mockMvc.get("/spaces/$spaceId/users")
            .andExpect {
                status { isOk() }
            }.andReturn().response.contentAsString
        val actualResponseDto = objectMapper.readValue(actualResponse, GetUsersInSpaceResponse::class.java)

        //then

        assertThat(actualResponseDto).isNotNull

        assertThat(actualResponseDto.users)
            .isNotNull
            .hasSize(6)
            .containsExactlyInAnyOrderElementsOf(
                users.mapIndexed { index, user ->
                    UserInSpaceDto(
                        user.userId,
                        spaceId,
                        mockPersonaResponse[index].username,
                        mockPersonaResponse[index].displayName,
                        user.creator,
                        mockPersonaResponse[index].avatarUrl!!.toUri(),
                        SimpleRoleDto(
                            mockAuthorizationResponse.roles[index].id,
                            mockAuthorizationResponse.roles[index].name,
                            mockAuthorizationResponse.roles[index].isVisible
                        )

                    )
                }
            )
        verify(bazarAuthorizationFeignClient, times(1)).getRoleNames(anyLong(), anyList())
        verify(bazarPersonaFeignClient, times(1)).getUsersByIds(anyList())
    }

    @Test
    @DisplayName("Trigger GET /spaces/{spaceId}/users , should return OK")
    fun getAllUsersEnriched_shouldReturnOk() {
        //given
        val spaceId = spaceCreator.create().id!!
        val randomUsers = List(5) {
            userSpaceCreator.create(spaceId)
        }
        val authenticatedUser = userSpaceCreator.create(spaceId, authenticatedUserId, creator = true)
        val users = randomUsers + authenticatedUser
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)

        val mockPersonaResponse = List(6) { index ->
            UserPersonaDto(
                users[index].userId,
                "test$index",
                "test$index",
                "https://test.s3/$index"
            )
        }

        val mockAuthorizationResponse = GetRoleNamesResponse(
            List(6) { index ->
                GetRoleNameDto(
                    index.toLong(),
                    "CustomRole$index",
                    users[index].userId.toString(),
                    true
                )
            }
        )

        whenever(bazarPersonaFeignClient.getUsersByIds(anyList())).thenReturn(mockPersonaResponse)
        whenever(bazarAuthorizationFeignClient.getRoleNames(anyLong(), anyList())).thenReturn(mockAuthorizationResponse)

        //when
        val actualResponse = mockMvc.get("/spaces/$spaceId/users")
            .andExpect {
                status { isOk() }
            }.andReturn().response.contentAsString
        val actualResponseDto = objectMapper.readValue(actualResponse, GetUsersInSpaceResponse::class.java)

        //then

        assertThat(actualResponseDto).isNotNull

        assertThat(actualResponseDto.users)
            .isNotNull
            .hasSize(6)
            .containsExactlyInAnyOrderElementsOf(
                users.mapIndexed { index, user ->
                    UserInSpaceDto(
                        user.userId,
                        spaceId,
                        mockPersonaResponse[index].username,
                        mockPersonaResponse[index].displayName,
                        user.creator,
                        mockPersonaResponse[index].avatarUrl!!.toUri(),
                        SimpleRoleDto(
                            mockAuthorizationResponse.roles[index].id,
                            mockAuthorizationResponse.roles[index].name,
                            mockAuthorizationResponse.roles[index].isVisible
                        )

                    )
                }
            )
        verify(bazarAuthorizationFeignClient, times(1)).getRoleNames(anyLong(), anyList())
        verify(bazarPersonaFeignClient, times(1)).getUsersByIds(anyList())
    }

    @Test
    @DisplayName("Trigger GET /spaces/{spaceId}/users, should return 403 due to lack of permission")
    fun getAllUsersEnriched_shouldReturn403() {
        //given
        val spaceId = spaceCreator.create().id!!
        repeat(5) {
            userSpaceCreator.create(spaceId)
        }
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)

        //when and then
        mockMvc.get("/spaces/$spaceId/users")
            .andExpect {
                status { isForbidden() }
            }

    }

    @Test
    @DisplayName("Trigger GET /spaces/{spaceId}/users/{userId}/raw, should return enriched user and call external API only once")
    fun getUserInSpace_shouldReturnOk() {
        //given
        val spaceId = spaceCreator.create().id!!
        userSpaceCreator.create(spaceId, authenticatedUserId)
        val requestedUser = userSpaceCreator.create(spaceId, UUID.randomUUID(), true)
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)

        //when
        val actualResponse = mockMvc.get("/v1/spaces/$spaceId/users/${requestedUser.userId}/raw")
            .andExpect {
                status { isOk() }
            }.andReturn().response.contentAsString
        val actualResponseDto = objectMapper.readValue(actualResponse, UserInSpaceRawDto::class.java)

        //then
        assertThat(actualResponseDto).isEqualTo(
            UserInSpaceRawDto(
                requestedUser.userId,
                spaceId,
                requestedUser.creator
            )
        )
    }

    @Test
    @DisplayName("Trigger GET /spaces/{spaceId}/users/{userId}/raw for authenticated user himself, should return enriched user")
    fun getUserInSpace_shouldReturnOk_whenAuthenticatedUserRequestsHimself() {
        //given
        val spaceId = spaceCreator.create().id!!
        userSpaceCreator.create(spaceId, authenticatedUserId, creator = true)
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)

        //when
        val actualResponse = mockMvc.get("/v1/spaces/$spaceId/users/$authenticatedUserId/raw")
            .andExpect {
                status { isOk() }
            }.andReturn().response.contentAsString
        val actualResponseDto = objectMapper.readValue(actualResponse, UserInSpaceRawDto::class.java)

        //then
        assertThat(actualResponseDto).isEqualTo(
            UserInSpaceRawDto(
                authenticatedUserId,
                spaceId,
                true
            )
        )
    }

    @Test
    @DisplayName("Trigger GET /spaces/{spaceId}/users/{userId}/raw, should return 404 when user is not member of the space")
    fun getUserInSpace_shouldReturn404() {
        //given
        val spaceId = spaceCreator.create().id!!
        userSpaceCreator.create(spaceId, authenticatedUserId)
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)
        //when and then
        mockMvc.get("/v1/spaces/$spaceId/users/${UUID.randomUUID()}/raw")
            .andExpect {
                status { isNotFound() }
            }
    }

    @Test
    @DisplayName("POST /space/user should add member and write MEMBER_ADDED outbox event")
    fun addUserToSpace_shouldAddMemberAndPublishEvent() {
        //given
        val spaceId = spaceCreator.create().id!!
        val userToAdd = UUID.randomUUID()
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)

        //when
        addUserToSpace(spaceId, userToAdd)
            .andExpect { status { is2xxSuccessful() } }

        //then
        val member = userSpaceEntityRepository.findAllBySpaceId(spaceId).single()
        assertThat(member.userId).isEqualTo(userToAdd)
        assertThat(member.creator).isFalse()

        val outbox = outboxTestHelper.findAll().single()
        assertThat(outbox.entity).isEqualTo(OutboxEntityType.SPACE_MEMBER)
        assertThat(outbox.entityId).isEqualTo("$spaceId:$userToAdd")
        val event = outboxTestHelper.findMemberEvents().single()
        assertThat(event).isEqualTo(
            SpaceMemberEventDto.Added(
                spaceId = spaceId,
                userId = userToAdd,
                updatedAt = member.updatedAt,
                addedByUserId = authenticatedUserId
            )
        )
    }

    @Test
    @DisplayName("POST /space/user should return 403 and write no outbox event without permission")
    fun addUserToSpace_withoutPermission_shouldNotPublishEvent() {
        //given
        val spaceId = spaceCreator.create().id!!
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)
        doThrow(ForbiddenException()).`when`(authorizer).authorizeOrThrow(any())

        //when
        addUserToSpace(spaceId, UUID.randomUUID())
            .andExpect { status { isForbidden() } }

        //then
        assertThat(userSpaceEntityRepository.findAllBySpaceId(spaceId)).isEmpty()
        assertThat(outboxTestHelper.findAll()).isEmpty()
    }

    @Test
    @DisplayName("DELETE /space/{spaceId}/user/{userId} should remove member and write MEMBER_REMOVED outbox event")
    fun deleteUserFromSpace_shouldRemoveMemberAndPublishEvent() {
        //given
        val spaceId = spaceCreator.create().id!!
        val owner = userSpaceCreator.create(spaceId, authenticatedUserId, creator = true)
        val memberToRemove = userSpaceCreator.create(spaceId)
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)
        val before = Instant.now()

        //when
        mockMvc.delete("/space/$spaceId/user/${memberToRemove.userId}")
            .andExpect { status { is2xxSuccessful() } }

        //then
        assertThat(userSpaceEntityRepository.findAllBySpaceId(spaceId).map { it.userId }).containsExactly(owner.userId)

        val outbox = outboxTestHelper.findAll().single()
        assertThat(outbox.entity).isEqualTo(OutboxEntityType.SPACE_MEMBER)
        assertThat(outbox.entityId).isEqualTo("$spaceId:${memberToRemove.userId}")

        val event = outboxTestHelper.findMemberEvents().single()
        assertThat(event)
            .usingRecursiveComparison()
            .ignoringFields("updatedAt")
            .isEqualTo(
                SpaceMemberEventDto.Removed(
                    spaceId = spaceId,
                    userId = memberToRemove.userId,
                    updatedAt = Instant.EPOCH,
                    removedByUserId = authenticatedUserId
                )
            )
        assertThat(event.updatedAt).isBetween(before, Instant.now())
    }

    @Test
    @DisplayName("DELETE /space/{spaceId}/user/{userId} should return 404 and write no outbox event when user is not a member")
    fun deleteUserFromSpace_notMember_shouldNotPublishEvent() {
        //given
        val spaceId = spaceCreator.create().id!!
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)

        //when
        mockMvc.delete("/space/$spaceId/user/${UUID.randomUUID()}")
            .andExpect { status { isNotFound() } }

        //then
        assertThat(outboxTestHelper.findAll()).isEmpty()
    }

    @Test
    @DisplayName("DELETE /space/{spaceId}/user/{userId} should return 403 and write no outbox event without permission")
    fun deleteUserFromSpace_withoutPermission_shouldNotPublishEvent() {
        //given
        val spaceId = spaceCreator.create().id!!
        val member = userSpaceCreator.create(spaceId)
        whenever(currentUserProvider.id).doReturn(authenticatedUserId)
        doThrow(ForbiddenException()).`when`(authorizer).authorizeOrThrow(any())

        //when
        mockMvc.delete("/space/$spaceId/user/${member.userId}")
            .andExpect { status { isForbidden() } }

        //then
        assertThat(userSpaceEntityRepository.findAllBySpaceId(spaceId)).hasSize(1)
        assertThat(outboxTestHelper.findAll()).isEmpty()
    }

    private fun addUserToSpace(spaceId: Long, userId: UUID): ResultActionsDsl =
        mockMvc.post("/space/user") {
            contentType = APPLICATION_JSON
            content = objectMapper.writeValueAsString(AddUserToSpaceDtoRequest(userId = userId, spaceId = spaceId))
        }

}
