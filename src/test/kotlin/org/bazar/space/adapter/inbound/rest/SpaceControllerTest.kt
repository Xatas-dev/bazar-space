package org.bazar.space.adapter.inbound.rest

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.bazar.space.BaseWebTest
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.space.event.SpaceEventDto
import org.bazar.space.adapter.outbound.userspace.event.SpaceMemberEventDto
import org.bazar.space.adapter.outbound.space.persistence.SpaceAvatarEntityRepository
import org.bazar.space.adapter.outbound.space.persistence.SpaceEntity
import org.bazar.space.adapter.outbound.space.persistence.SpaceEntityRepository
import org.bazar.space.adapter.outbound.userspace.persistence.UserSpaceEntityRepository
import org.bazar.space.application.shared.port.out.CurrentUserProvider
import org.bazar.space.domain.auth.AuthorizationCheck
import org.bazar.space.domain.auth.Permission
import org.bazar.space.domain.exception.ForbiddenException
import org.bazar.space.model.GetSpacesResponse
import org.bazar.space.utils.SpaceAvatarCreator
import org.bazar.space.utils.SpaceCreator
import org.bazar.space.utils.UserSpaceCreator
import org.bazar.space.utils.repository.OutboxTestHelper
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.time.Instant


class SpaceControllerTest : BaseWebTest() {

    @Autowired
    lateinit var spaceRepository: SpaceEntityRepository

    @Autowired
    lateinit var spaceAvatarEntityRepository: SpaceAvatarEntityRepository

    @Autowired
    lateinit var userRepository: UserSpaceEntityRepository

    @Autowired
    lateinit var outboxTestHelper: OutboxTestHelper

    @Autowired
    lateinit var spaceCreator: SpaceCreator

    @Autowired
    lateinit var spaceAvatarCreator: SpaceAvatarCreator


    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Autowired
    lateinit var userSpaceCreator: UserSpaceCreator

    @MockitoBean
    lateinit var currentUserProvider: CurrentUserProvider

    @Test
    @DisplayName("Create space with name, make sure it persist, response is 200")
    fun createSpaceWithName_ShouldReturnNewSpace() {
        val spaceName = "DOTA2"
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)
        //when
        mockMvc.post("/space") {
            accept = APPLICATION_JSON
            param("name", spaceName)
        }.andExpect {
            status { is2xxSuccessful() }
            jsonPath("$.name") { value(spaceName) }
        }
        val spaces = spaceRepository.findAll()
        val users = userRepository.findAll()
        assertThat(spaces).hasSize(1)
        val space = spaces.first()
        assertThat(space.name).isEqualTo(spaceName)
        assertThat(space.joinCode).isNotNull.isNotBlank.hasSize(22)
        assertThat(users)
            .hasSize(1)
        val user = users.first()
        assertThat(user.creator).isTrue

        val outboxes = outboxTestHelper.findAll()
        assertThat(outboxes).extracting({ it.entity }, { it.entityId }).containsExactlyInAnyOrder(
            tuple(OutboxEntityType.SPACE, space.id.toString()),
            tuple(OutboxEntityType.SPACE_MEMBER, "${space.id}:$authenticatedUserId")
        )
        val spaceOutbox = outboxes.single { it.entity == OutboxEntityType.SPACE }
        assertThat(objectMapper.readTree(spaceOutbox.payload).has("avatarUrl")).isTrue()
        assertThat(outboxTestHelper.findSpaceEvents()).containsExactly(
            SpaceEventDto.Created(
                spaceId = space.id!!,
                updatedAt = space.updatedAt,
                createdByUserId = authenticatedUserId,
                name = spaceName,
                avatarUrl = null
            )
        )
        assertThat(outboxTestHelper.findMemberEvents()).containsExactly(
            SpaceMemberEventDto.Added(
                spaceId = space.id!!,
                userId = authenticatedUserId,
                updatedAt = user.updatedAt,
                addedByUserId = authenticatedUserId
            )
        )
        assertThat(space.createdAt).isEqualTo(space.updatedAt)
    }

    @Test
    @DisplayName("Patch space name, should update and return 200")
    fun patchSpaceName_ShouldReturnOk() {
        val newName = "DOTA2"
        val spaceInDb = spaceCreator.create()
        //when
        mockMvc.patch("/space/${spaceInDb.id}") {
            accept = APPLICATION_JSON
            param("name", newName)
        }.andExpect {
            status { is2xxSuccessful() }
            jsonPath("$.name") { value(newName) }
            jsonPath("$.id") { value(spaceInDb.id!!) }
        }
        //then
        val spaces = spaceRepository.findAll()
        assertThat(spaces)
            .hasSize(1)
            .extracting(SpaceEntity::name)
            .containsExactlyInAnyOrder(tuple(newName))

        val updated = spaces.single()
        assertThat(updated.updatedAt).isAfter(spaceInDb.updatedAt)
        assertThat(outboxTestHelper.findAll()).hasSize(1)
        assertThat(outboxTestHelper.findSpaceOutboxEvents()).containsExactly(
            spaceInDb.id.toString() to SpaceEventDto.Updated(
                spaceId = spaceInDb.id!!,
                updatedAt = updated.updatedAt,
                name = newName,
                avatarUrl = null
            )
        )
    }

    @Test
    @DisplayName("Patch space name should publish UPDATE with the active avatar url")
    fun patchSpaceName_withActiveAvatar_shouldPublishUpdateWithAvatarUrl() {
        val spaceInDb = spaceCreator.create()
        spaceAvatarCreator.create(spaceInDb.id!!, isActive = false, url = "https://s3.test/old")
        val activeAvatar = spaceAvatarCreator.create(spaceInDb.id, isActive = true)
        //when
        mockMvc.patch("/space/${spaceInDb.id}") {
            accept = APPLICATION_JSON
            param("name", "renamed")
        }.andExpect {
            status { is2xxSuccessful() }
        }
        //then
        val updated = spaceRepository.findById(spaceInDb.id).get()
        assertThat(outboxTestHelper.findAll()).hasSize(1)
        assertThat(outboxTestHelper.findSpaceOutboxEvents()).containsExactly(
            spaceInDb.id.toString() to SpaceEventDto.Updated(
                spaceId = spaceInDb.id,
                updatedAt = updated.updatedAt,
                name = "renamed",
                avatarUrl = activeAvatar.url
            )
        )
    }

    @Test
    @DisplayName("Patch space name should return 403 and publish nothing without permission")
    fun patchSpaceName_withoutPermission_shouldNotPublish() {
        val spaceInDb = spaceCreator.create()
        doThrow(ForbiddenException()).whenever(authorizer).authorizeOrThrow(any())
        //when
        mockMvc.patch("/space/${spaceInDb.id}") {
            accept = APPLICATION_JSON
            param("name", "renamed")
        }.andExpect {
            status { isForbidden() }
        }
        //then
        assertThat(spaceRepository.findById(spaceInDb.id!!).get().name).isEqualTo(spaceInDb.name)
        assertThat(outboxTestHelper.findAll()).isEmpty()
    }

    @Test
    @DisplayName("GET /space should return space info with active avatar url")
    fun getAllSpaces_shouldReturnAvatarUrl() {
        val spaceId = spaceCreator.create().id!!
        userSpaceCreator.create(spaceId, authenticatedUserId, creator = true)
        val avatarUrl = "https://s3.bazar/space-avatar"
        spaceAvatarCreator.create(spaceId, url = avatarUrl)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        val actualResponse = mockMvc.get("/space") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { is2xxSuccessful() }
        }.andReturn().response.contentAsString

        val dto = objectMapper.readValue(actualResponse, GetSpacesResponse::class.java)

        assertThat(dto.spaces).hasSize(1)
        assertThat(dto.spaces!!.first().avatarUrl).isEqualTo(avatarUrl)
    }

    @Test
    @DisplayName($$"DELETE /space/${spaceId}, should delete and return OK")
    fun deleteSpace_ShouldDelete() {
        //given
        val spaceInDb = spaceCreator.create()
        val avatarInDb = spaceAvatarCreator.create(spaceInDb.id!!)
        //when
        mockMvc.delete("/space/${spaceInDb.id}") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { is2xxSuccessful() }
        }

        //then
        assertThat(spaceRepository.findAll()).isEmpty()

        val outbox = outboxTestHelper.findAll().single()
        assertThat(outbox.entity).isEqualTo(OutboxEntityType.SPACE)
        assertThat(outbox.entityId).isEqualTo(spaceInDb.id.toString())
        assertThat(outboxTestHelper.findSpaceEvents())
            .singleElement()
            .isInstanceOf(SpaceEventDto.Deleted::class.java)
            .usingRecursiveComparison()
            .ignoringFields("updatedAt")
            .isEqualTo(SpaceEventDto.Deleted(spaceId = spaceInDb.id!!, updatedAt = Instant.EPOCH))
    }

    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-link should return invite link built from base url and join code")
    fun getSpaceJoinLink_shouldReturnLink() {
        val space = spaceCreator.create()
        val user = userSpaceCreator.create(space.id!!, authenticatedUserId)

        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        mockMvc.get("/v1/spaces/${space.id}/join-link") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isOk() }
            jsonPath("$.url") { value("https://bazar-space.ru/join/${space.joinCode}") }
        }

        verify(authorizer).authorizeOrThrow(AuthorizationCheck(space.id, Permission.SPACE_USER_ADD))
    }

    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-link should return 403 when user has no space_users:ADD permission")
    fun getSpaceJoinLink_shouldReturn403() {
        val space = spaceCreator.create()
        doThrow(ForbiddenException()).whenever(authorizer).authorizeOrThrow(any())

        mockMvc.get("/v1/spaces/${space.id}/join-link") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
            jsonPath("$.url") { doesNotExist() }
        }
    }

    @Test
    @DisplayName("GET /v1/spaces/{spaceId}/join-link should return 404 SPACE_NOT_FOUND when space does not exist")
    fun getSpaceJoinLink_shouldReturn404() {
        mockMvc.get("/v1/spaces/${Long.MAX_VALUE}/join-link") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("SPACE_NOT_FOUND") }
        }
    }

    @Test
    @DisplayName("GET /space should not expose join code")
    fun getAllSpaces_shouldNotExposeJoinCode() {
        val spaceId = spaceCreator.create().id!!
        userSpaceCreator.create(spaceId, authenticatedUserId, creator = true)
        whenever(currentUserProvider.id).thenReturn(authenticatedUserId)

        mockMvc.get("/space") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isOk() }
            jsonPath("$.spaces[0].id") { value(spaceId) }
            jsonPath("$.spaces[0].joinCode") { doesNotExist() }
        }
    }

    @Test
    @DisplayName("GET /v1/spaces/by-code/{code} should return only name and active avatar url without auth checks")
    fun getSpacePreviewByJoinCode_shouldReturnNameAndAvatar() {
        val space = spaceCreator.create(name = "Въебулики")
        val avatarUrl = "https://cdn.bazar-space.ru/spaces/${space.id}/avatar.png"
        spaceAvatarCreator.create(space.id!!, url = avatarUrl, isActive = true)
        spaceAvatarCreator.create(space.id, url = "https://cdn.bazar-space.ru/old.png", isActive = false)

        mockMvc.get("/v1/spaces/by-code/${space.joinCode}") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isOk() }
            content { json("""{"name":"Въебулики","avatarUrl":"$avatarUrl"}""", JsonCompareMode.STRICT) }
        }

        verifyNoInteractions(authorizer, currentUserProvider)
    }

    @Test
    @DisplayName("GET /v1/spaces/by-code/{code} should return null avatar url when space has no active avatar")
    fun getSpacePreviewByJoinCode_withoutAvatar_shouldReturnNameOnly() {
        val space = spaceCreator.create(name = "No avatar")

        mockMvc.get("/v1/spaces/by-code/${space.joinCode}") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isOk() }
            jsonPath("$.name") { value("No avatar") }
            jsonPath("$.avatarUrl") { doesNotExist() }
        }
    }

    @Test
    @DisplayName("GET /v1/spaces/by-code/{code} should return 404 SPACE_NOT_FOUND for unknown code")
    fun getSpacePreviewByJoinCode_unknownCode_shouldReturn404() {
        spaceCreator.create()

        mockMvc.get("/v1/spaces/by-code/unknown-code") {
            accept = APPLICATION_JSON
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("SPACE_NOT_FOUND") }
        }
    }
}
