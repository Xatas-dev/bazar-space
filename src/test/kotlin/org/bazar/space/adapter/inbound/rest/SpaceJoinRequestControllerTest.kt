package org.bazar.space.adapter.inbound.rest

import org.assertj.core.api.Assertions.assertThat
import org.bazar.space.BaseWebTest
import org.bazar.space.adapter.inbound.rest.error.ApiErrorResponse
import org.bazar.space.adapter.outbound.client.BazarPersonaFeignClient
import org.bazar.space.adapter.outbound.joinrequest.persistence.SpaceJoinRequestEntityRepository
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.userspace.event.SpaceMemberEventDto
import org.bazar.space.adapter.outbound.userspace.persistence.UserSpaceEntityRepository
import org.bazar.space.application.joinrequest.port.out.SpaceJoinRequestRepositoryPort
import org.bazar.space.application.shared.port.out.CurrentUserProvider
import org.bazar.space.application.userspace.port.out.UserPersonaDto
import org.bazar.space.domain.auth.AuthorizationCheck
import org.bazar.space.domain.auth.Permission
import org.bazar.space.domain.exception.ForbiddenException
import org.bazar.space.domain.exception.NotAuthenticatedException
import org.bazar.space.infrastructure.config.app.AppConfigurationProperties
import org.bazar.space.model.ApproveJoinRequestsRequest
import org.bazar.space.model.ApproveJoinRequestsResponse
import org.bazar.space.model.JoinRequestDto
import org.bazar.space.model.JoinRequestUserDto
import org.bazar.space.model.JoinRequestsPageResponse
import org.bazar.space.model.RejectJoinRequestsRequest
import org.bazar.space.model.RejectJoinRequestsResponse
import org.bazar.space.model.SpaceJoinRequestResponse
import org.bazar.space.utils.SpaceCreator
import org.bazar.space.utils.SpaceJoinRequestCreator
import org.bazar.space.utils.UserSpaceCreator
import org.bazar.space.utils.repository.OutboxTestHelper
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class SpaceJoinRequestControllerTest : BaseWebTest() {

    @Autowired
    lateinit var spaceCreator: SpaceCreator

    @Autowired
    lateinit var userSpaceCreator: UserSpaceCreator

    @Autowired
    lateinit var spaceJoinRequestCreator: SpaceJoinRequestCreator

    @Autowired
    lateinit var spaceJoinRequestEntityRepository: SpaceJoinRequestEntityRepository

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @MockitoBean
    lateinit var currentUserProvider: CurrentUserProvider

    @Autowired
    lateinit var userSpaceEntityRepository: UserSpaceEntityRepository

    @Autowired
    lateinit var appProperties: AppConfigurationProperties

    @MockitoSpyBean
    lateinit var spaceJoinRequestRepositoryPort: SpaceJoinRequestRepositoryPort

    @MockitoBean
    lateinit var bazarPersonaFeignClient: BazarPersonaFeignClient

    @Autowired
    lateinit var outboxTestHelper: OutboxTestHelper


    @Test
    @DisplayName("POST /v1/spaces/by-code/{code}/join-requests should create join request for current user")
    fun createJoinRequest_shouldCreateRequest() {
        val space = spaceCreator.create()
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)
        val before = Instant.now()

        val response = createJoinRequest(space.joinCode)
            .andExpect { status { isOk() } }
            .body<SpaceJoinRequestResponse>()

        val requests = spaceJoinRequestEntityRepository.findAll().toList()
        assertThat(requests).hasSize(1)
        val stored = requests.single()
        assertThat(stored.spaceId).isEqualTo(space.id)
        assertThat(stored.userId).isEqualTo(authenticatedUserId)
        assertThat(response.createdAt).isEqualTo(stored.createdAt).isAfterOrEqualTo(before)
        verifyNoInteractions(authorizer)
    }

    @Test
    @DisplayName("POST /v1/spaces/by-code/{code}/join-requests should return existing request when it was already submitted")
    fun createJoinRequest_whenAlreadyRequested_shouldReturnExistingRequest() {
        val space = spaceCreator.create()
        val existing = spaceJoinRequestCreator.create(
            spaceId = space.id!!,
            userId = authenticatedUserId
        )
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val response = createJoinRequest(space.joinCode)
            .andExpect { status { isOk() } }
            .body<SpaceJoinRequestResponse>()

        val stored = spaceJoinRequestEntityRepository.findAll().single()
        assertThat(stored.id).isEqualTo(existing.id)
        assertThat(response.createdAt).isEqualTo(stored.createdAt)
    }

    @Test
    @DisplayName("POST /v1/spaces/by-code/{code}/join-requests twice should be idempotent")
    fun createJoinRequest_twice_shouldReturnSameRequest() {
        val space = spaceCreator.create()
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val first = createJoinRequest(space.joinCode).andExpect { status { isOk() } }.body<SpaceJoinRequestResponse>()
        val second = createJoinRequest(space.joinCode).andExpect { status { isOk() } }.body<SpaceJoinRequestResponse>()

        assertThat(second).isEqualTo(first)
        assertThat(spaceJoinRequestEntityRepository.findAll()).hasSize(1)
    }

    @Test
    @DisplayName("POST /v1/spaces/by-code/{code}/join-requests should return 409 USER_ALREADY_IN_SPACE for a member")
    fun createJoinRequest_whenAlreadyMember_shouldReturn409() {
        val space = spaceCreator.create()
        userSpaceCreator.create(space.id!!, authenticatedUserId)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val error = createJoinRequest(space.joinCode)
            .andExpect { status { isConflict() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("USER_ALREADY_IN_SPACE")

        assertThat(spaceJoinRequestEntityRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("POST /v1/spaces/by-code/{code}/join-requests should return 404 SPACE_NOT_FOUND for unknown code")
    fun createJoinRequest_unknownCode_shouldReturn404() {
        spaceCreator.create()
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val error = createJoinRequest("unknown-code")
            .andExpect { status { isNotFound() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("SPACE_NOT_FOUND")

        assertThat(spaceJoinRequestEntityRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("POST /v1/spaces/by-code/{code}/join-requests should return 401 for unauthenticated user")
    fun createJoinRequest_unauthenticated_shouldReturn401() {
        val space = spaceCreator.create()
        whenever(currentUserProvider.id).thenThrow(NotAuthenticatedException())

        val error = createJoinRequest(space.joinCode)
            .andExpect { status { isUnauthorized() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("NOT_AUTHENTICATED")

        assertThat(spaceJoinRequestEntityRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve should add selected users as members and delete their requests")
    fun approveJoinRequests_selected_shouldApprove() {
        val space = spaceCreator.create()
        val first = spaceJoinRequestCreator.create(space.id!!)
        val second = spaceJoinRequestCreator.create(space.id)
        val notSelected = spaceJoinRequestCreator.create(space.id)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val response = approve(space.id, ApproveJoinRequestsRequest(requestIds = listOf(first.id!!, second.id!!)))
            .andExpect { status { isOk() } }
            .body<ApproveJoinRequestsResponse>()

        assertThat(response.approvedCount).isEqualTo(2)
        val members = userSpaceEntityRepository.findAllBySpaceId(space.id)
        assertThat(members.map { it.userId }).containsExactlyInAnyOrder(first.userId, second.userId)
        assertThat(members.map { it.creator }).containsOnly(false)
        assertThat(spaceJoinRequestEntityRepository.findAll().map { it.id }).containsExactly(notSelected.id)
        verify(authorizer).authorizeOrThrow(AuthorizationCheck(space.id, Permission.SPACE_USER_ADD))
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve should skip request ids of another space")
    fun approveJoinRequests_requestOfAnotherSpace_shouldNotBeApproved() {
        val space = spaceCreator.create()
        val otherSpace = spaceCreator.create()
        val own = spaceJoinRequestCreator.create(space.id!!)
        val foreign = spaceJoinRequestCreator.create(otherSpace.id!!)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val response = approve(space.id, ApproveJoinRequestsRequest(requestIds = listOf(own.id!!, foreign.id!!)))
            .andExpect { status { isOk() } }
            .body<ApproveJoinRequestsResponse>()

        assertThat(response.approvedCount).isEqualTo(1)
        assertThat(userSpaceEntityRepository.findAllBySpaceId(space.id).map { it.userId }).containsExactly(own.userId)
        assertThat(userSpaceEntityRepository.findAllBySpaceId(otherSpace.id)).isEmpty()
        assertThat(spaceJoinRequestEntityRepository.findAll().map { it.id }).containsExactly(foreign.id)
        assertThat(outboxTestHelper.findMemberOutboxEvents())
            .singleElement()
            .satisfies({ (key, event) ->
                assertThat(key).isEqualTo("${space.id}:${own.userId}")
                assertThat(event.userId).isEqualTo(own.userId)
            })
        assertThat(outboxTestHelper.findAll()).hasSize(1)
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve should write MEMBER_ADDED outbox event for each approved user")
    fun approveJoinRequests_selected_shouldPublishMemberAddedEvents() {
        val space = spaceCreator.create()
        val first = spaceJoinRequestCreator.create(space.id!!)
        val second = spaceJoinRequestCreator.create(space.id)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        approve(space.id, ApproveJoinRequestsRequest(requestIds = listOf(first.id!!, second.id!!)))
            .andExpect { status { isOk() } }

        val members = userSpaceEntityRepository.findAllBySpaceId(space.id)
        val outboxes = outboxTestHelper.findAll()
        assertThat(outboxes)
            .hasSize(2)
            .allSatisfy { assertThat(it.entity).isEqualTo(OutboxEntityType.SPACE_MEMBER) }
            .extracting<String> { it.entityId }
            .containsExactlyInAnyOrderElementsOf(members.map { "${space.id}:${it.userId}" })
        assertThat(outboxTestHelper.findMemberEvents())
            .containsExactlyInAnyOrderElementsOf(
                members.map {
                    SpaceMemberEventDto.Added(
                        spaceId = space.id,
                        userId = it.userId,
                        updatedAt = it.updatedAt,
                        addedByUserId = authenticatedUserId
                    )
                }
            )
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve should not publish event for user who is already a member")
    fun approveJoinRequests_alreadyMember_shouldPublishEventOnlyForNewMembers() {
        val space = spaceCreator.create()
        val existingMember = userSpaceCreator.create(space.id!!, creator = true)
        val existingMemberRequest = spaceJoinRequestCreator.create(space.id, existingMember.userId)
        val newUserRequest = spaceJoinRequestCreator.create(space.id)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        approve(space.id, ApproveJoinRequestsRequest(requestIds = listOf(existingMemberRequest.id!!, newUserRequest.id!!)))
            .andExpect { status { isOk() } }

        val members = userSpaceEntityRepository.findAllBySpaceId(space.id)
        assertThat(members.map { it.userId }).containsExactlyInAnyOrder(existingMember.userId, newUserRequest.userId)
        assertThat(members.single { it.userId == existingMember.userId }.creator).isTrue()
        assertThat(spaceJoinRequestEntityRepository.findAll()).isEmpty()
        assertThat(outboxTestHelper.findAll()).hasSize(1)
        assertThat(outboxTestHelper.findMemberOutboxEvents()).containsExactly(
            "${space.id}:${newUserRequest.userId}" to SpaceMemberEventDto.Added(
                spaceId = space.id,
                userId = newUserRequest.userId,
                updatedAt = members.single { it.userId == newUserRequest.userId }.updatedAt,
                addedByUserId = authenticatedUserId
            )
        )
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve with all=true should publish event for every request across batches")
    fun approveJoinRequests_all_shouldPublishEventForEveryApprovedUser() {
        val space = spaceCreator.create()
        val requests = spaceJoinRequestCreator.createMany(space.id!!, appProperties.database.batchSize + 1)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val response = approve(space.id, ApproveJoinRequestsRequest(all = true))
            .andExpect { status { isOk() } }
            .body<ApproveJoinRequestsResponse>()

        assertThat(response.approvedCount).isEqualTo(requests.size)
        assertThat(outboxTestHelper.findAll())
            .allSatisfy { assertThat(it.entity).isEqualTo(OutboxEntityType.SPACE_MEMBER) }
            .extracting<String> { it.entityId }
            .containsExactlyInAnyOrderElementsOf(requests.map { "${space.id}:${it.userId}" })
        assertThat(outboxTestHelper.findMemberEvents())
            .allSatisfy {
                assertThat(it).isInstanceOf(SpaceMemberEventDto.Added::class.java)
                assertThat(it.spaceId).isEqualTo(space.id)
            }
            .extracting<UUID> { it.userId }
            .containsExactlyInAnyOrderElementsOf(requests.map { it.userId })
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve should return 403 without space_users:ADD permission")
    fun approveJoinRequests_withoutPermission_shouldReturn403() {
        val space = spaceCreator.create()
        val request = spaceJoinRequestCreator.create(space.id!!)
        doThrow(ForbiddenException()).whenever(authorizer).authorizeOrThrow(any())

        val error = approve(space.id, ApproveJoinRequestsRequest(requestIds = listOf(request.id!!)))
            .andExpect { status { isForbidden() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("FORBIDDEN")
        assertThat(userSpaceEntityRepository.findAllBySpaceId(space.id)).isEmpty()
        assertThat(spaceJoinRequestEntityRepository.findAll()).hasSize(1)
        assertThat(outboxTestHelper.findAll()).isEmpty()
    }

    @Test
    @DisplayName("POST /v1/spaces/{spaceId}/join-requests/approve should return 400 VALIDATION_ERROR for invalid body")
    fun approveJoinRequests_invalidBody_shouldReturn400() {
        val space = spaceCreator.create()
        val request = spaceJoinRequestCreator.create(space.id!!)
        val invalidRequests = listOf(
            ApproveJoinRequestsRequest(requestIds = null, all = null),
            ApproveJoinRequestsRequest(requestIds = listOf(request.id!!), all = true),
            ApproveJoinRequestsRequest(requestIds = null, all = false),
        )

        invalidRequests.forEach { invalidRequest ->
            val error = approve(space.id, invalidRequest)
                .andExpect { status { isBadRequest() } }
                .body<ApiErrorResponse>()

            assertThat(error.code).describedAs(invalidRequest.toString()).isEqualTo("VALIDATION_ERROR")
            assertThat(error.message).describedAs(invalidRequest.toString()).isEqualTo("Ошибка валидации")
        }
        assertThat(spaceJoinRequestEntityRepository.findAll()).hasSize(1)
    }


    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-requests should return requests with user info, newest first")
    fun getJoinRequests_shouldReturnRequestsWithUsersNewestFirst() {
        val space = spaceCreator.create()
        val now = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val older = spaceJoinRequestCreator.create(space.id!!, createdAt = now.minusSeconds(60))
        val newer = spaceJoinRequestCreator.create(space.id, createdAt = now)
        spaceJoinRequestCreator.create(spaceCreator.create().id!!)
        whenever(bazarPersonaFeignClient.getUsersByIds(any())).thenReturn(
            listOf(persona(older.userId, "ivan.petrov"), persona(newer.userId, "anna.ivanova"))
        )

        val response = getJoinRequests(space.id)
            .andExpect { status { isOk() } }
            .body<JoinRequestsPageResponse>()

        assertThat(response.page).isZero()
        assertThat(response.propertySize).isEqualTo(20)
        assertThat(response.total).isEqualTo(2)
        assertThat(response.items).containsExactly(
            JoinRequestDto(
                id = newer.id!!,
                user = JoinRequestUserDto(
                    userId = newer.userId,
                    username = "anna.ivanova",
                    displayName = "anna.ivanova name",
                    avatarUrl = "https://cdn.bazar-space.ru/users/${newer.userId}.png"
                ),
                createdAt = newer.createdAt
            ),
            JoinRequestDto(
                id = older.id!!,
                user = JoinRequestUserDto(
                    userId = older.userId,
                    username = "ivan.petrov",
                    displayName = "ivan.petrov name",
                    avatarUrl = "https://cdn.bazar-space.ru/users/${older.userId}.png"
                ),
                createdAt = older.createdAt
            ),
        )
        verify(authorizer).authorizeOrThrow(AuthorizationCheck(space.id, Permission.SPACE_USER_ADD))
        verify(bazarPersonaFeignClient, times(1)).getUsersByIds(any())
    }

    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-requests should return only user id when user service has no data")
    fun getJoinRequests_userServiceWithoutUser_shouldReturnUserIdOnly() {
        val space = spaceCreator.create()
        val request = spaceJoinRequestCreator.create(space.id!!)
        whenever(bazarPersonaFeignClient.getUsersByIds(any())).thenReturn(emptyList())

        val response = getJoinRequests(space.id)
            .andExpect { status { isOk() } }
            .body<JoinRequestsPageResponse>()

        assertThat(response.items.single().user).isEqualTo(JoinRequestUserDto(userId = request.userId))
    }

    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-requests should return 404 SPACE_NOT_FOUND for unknown space")
    fun getJoinRequests_unknownSpace_shouldReturn404() {
        val error = getJoinRequests(Long.MAX_VALUE)
            .andExpect { status { isNotFound() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("SPACE_NOT_FOUND")
    }

    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-requests should return 403 without space_users:ADD permission")
    fun getJoinRequests_withoutPermission_shouldReturn403() {
        val space = spaceCreator.create()
        spaceJoinRequestCreator.create(space.id!!)
        doThrow(ForbiddenException()).whenever(authorizer).authorizeOrThrow(any())

        val error = getJoinRequests(space.id)
            .andExpect { status { isForbidden() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("FORBIDDEN")
        verifyNoInteractions(bazarPersonaFeignClient)
    }

    private fun getJoinRequests(spaceId: Long, page: Int? = null, size: Int? = null): ResultActionsDsl =
        mockMvc.get("/v1/spaces/$spaceId/join-requests") {
            accept = APPLICATION_JSON
            page?.let { param("page", it.toString()) }
            size?.let { param("size", it.toString()) }
        }

    private fun persona(userId: UUID, username: String) = UserPersonaDto(
        id = userId,
        username = username,
        displayName = "$username name",
        avatarUrl = "https://cdn.bazar-space.ru/users/$userId.png"
    )

    @Test
    @DisplayName("DELETE /v1/spaces/{spaceId}/join-requests should reject selected requests")
    fun rejectJoinRequests_selected_shouldDeleteRequests() {
        val space = spaceCreator.create()
        val first = spaceJoinRequestCreator.create(space.id!!)
        val second = spaceJoinRequestCreator.create(space.id)
        val notSelected = spaceJoinRequestCreator.create(space.id)

        val response = reject(space.id, RejectJoinRequestsRequest(requestIds = listOf(first.id!!, second.id!!)))
            .andExpect { status { isOk() } }
            .body<RejectJoinRequestsResponse>()

        assertThat(response.rejectedCount).isEqualTo(2)
        assertThat(spaceJoinRequestEntityRepository.findAll().map { it.id }).containsExactly(notSelected.id)
        assertThat(userSpaceEntityRepository.findAllBySpaceId(space.id)).isEmpty()
        verify(authorizer).authorizeOrThrow(AuthorizationCheck(space.id, Permission.SPACE_USER_ADD))
    }

    @Test
    @DisplayName("DELETE /v1/spaces/{spaceId}/join-requests should not delete request of another space")
    fun rejectJoinRequests_requestOfAnotherSpace_shouldNotBeDeleted() {
        val space = spaceCreator.create()
        val otherSpace = spaceCreator.create()
        val own = spaceJoinRequestCreator.create(space.id!!)
        val foreign = spaceJoinRequestCreator.create(otherSpace.id!!)

        val response = reject(space.id, RejectJoinRequestsRequest(requestIds = listOf(own.id!!, foreign.id!!)))
            .andExpect { status { isOk() } }
            .body<RejectJoinRequestsResponse>()

        assertThat(response.rejectedCount).isEqualTo(1)
        assertThat(spaceJoinRequestEntityRepository.findAll().map { it.id }).containsExactly(foreign.id)
    }

    @Test
    @DisplayName("DELETE /v1/spaces/{spaceId}/join-requests should return 403 without space_users:ADD permission")
    fun rejectJoinRequests_withoutPermission_shouldReturn403() {
        val space = spaceCreator.create()
        val request = spaceJoinRequestCreator.create(space.id!!)
        doThrow(ForbiddenException()).whenever(authorizer).authorizeOrThrow(any())

        val error = reject(space.id, RejectJoinRequestsRequest(requestIds = listOf(request.id!!)))
            .andExpect { status { isForbidden() } }
            .body<ApiErrorResponse>()

        assertThat(error.code).isEqualTo("FORBIDDEN")
        assertThat(spaceJoinRequestEntityRepository.findAll()).hasSize(1)
    }

    @Test
    @DisplayName("DELETE /v1/spaces/{spaceId}/join-requests should return 400 VALIDATION_ERROR for invalid body")
    fun rejectJoinRequests_invalidBody_shouldReturn400() {
        val space = spaceCreator.create()
        val request = spaceJoinRequestCreator.create(space.id!!)
        val invalidRequests = listOf(
            RejectJoinRequestsRequest(requestIds = null, all = null),
            RejectJoinRequestsRequest(requestIds = listOf(request.id!!), all = true),
            RejectJoinRequestsRequest(requestIds = null, all = false),
        )

        invalidRequests.forEach { invalidRequest ->
            val error = reject(space.id, invalidRequest)
                .andExpect { status { isBadRequest() } }
                .body<ApiErrorResponse>()

            assertThat(error.code).describedAs(invalidRequest.toString()).isEqualTo("VALIDATION_ERROR")
        }
        assertThat(spaceJoinRequestEntityRepository.findAll()).hasSize(1)
    }

    private fun reject(spaceId: Long, request: RejectJoinRequestsRequest): ResultActionsDsl =
        mockMvc.delete("/v1/spaces/$spaceId/join-requests") {
            accept = APPLICATION_JSON
            contentType = APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }

    private fun approve(spaceId: Long, request: ApproveJoinRequestsRequest): ResultActionsDsl =
        approve(spaceId, objectMapper.writeValueAsString(request))

    private fun approve(spaceId: Long, body: String): ResultActionsDsl =
        mockMvc.post("/v1/spaces/$spaceId/join-requests/approve") {
            accept = APPLICATION_JSON
            contentType = APPLICATION_JSON
            content = body
        }

    private fun createJoinRequest(code: String): ResultActionsDsl =
        mockMvc.post("/v1/spaces/by-code/$code/join-requests") {
            accept = APPLICATION_JSON
        }

    private inline fun <reified T : Any> ResultActionsDsl.body(): T =
        objectMapper.readValue(andReturn().response.contentAsString, T::class.java)
}
