package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.dto.AccountRegionsResponseDto
import io.smileinspector.ams.dto.RegionDto
import io.smileinspector.ams.dto.UpdateAccountRegionsRequestDto
import io.smileinspector.ams.entity.AccountRegion
import io.smileinspector.ams.entity.RegionSettings
import io.smileinspector.ams.repository.AccountRegionRepository
import jakarta.inject.Singleton
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class AccountRegionService(
    private val accountRegionRepository: AccountRegionRepository,
    private val userSecurityContext: UserSecurityContext,
    @Property(name = "regions.default-region") private val configDefaultRegion: String,
) {

    suspend fun getAccountRegions(accountUid: UUID): AccountRegionsResponseDto =
        toResponse(accountRegionRepository.findByAccountUid(accountUid), accountRegionRepository.findAllRegionSettings())

    suspend fun updateAccountRegions(accountUid: UUID, request: UpdateAccountRegionsRequestDto): AccountRegionsResponseDto {
        val defaultRegion = request.defaultRegion
        request.enabledRegions?.let {
            require(defaultRegion in it) { "Default region $defaultRegion must be enabled" }
        }

        val allSettings = accountRegionRepository.findAllRegionSettings()
        val accountRegion = accountRegionRepository.findByAccountUid(accountUid)
        val selected = request.enabledRegions.orEmpty() + defaultRegion
        val selectedHiddenRegions = selected.filterNot { findRegion(it, allSettings).isPublic }.toSet()

        val notAvailableRegions = selectedHiddenRegions - availableRegions(accountRegion)
        if (notAvailableRegions.isNotEmpty() && !userSecurityContext.hasRootPermission()) {
            // A parent may give its own hidden regions to a sub-account
            val callerRegions = availableRegions(accountRegionRepository.findByAccountUid(userSecurityContext.getAccountUid()))
            require(callerRegions.containsAll(notAvailableRegions)) {
                "Regions $notAvailableRegions are not available for account $accountUid"
            }
        }

        val updated = AccountRegion(
            accountUid = accountUid.toString(),
            defaultRegion = defaultRegion,
            hiddenRegions = accountRegion?.hiddenRegions.orEmpty() + selectedHiddenRegions,
            enabledRegions = request.enabledRegions ?: accountRegion?.enabledRegions?.plus(defaultRegion),
            mirroredRegions = accountRegion?.mirroredRegions,
        )
        accountRegionRepository.save(updated)
        logger.info { "Regions of account $accountUid are updated: default $defaultRegion, enabled ${updated.enabledRegions}" }

        return toResponse(updated, allSettings)
    }

    suspend fun checkSubAccountRegions(defaultRegion: String?, enabledRegions: List<String>?) {
        if (defaultRegion == null && enabledRegions == null) return
        enabledRegions?.let {
            require(it.isNotEmpty()) { "Enabled regions must not be empty" }
            require(defaultRegion == null || defaultRegion in it) {
                "Default region $defaultRegion must be enabled"
            }
        }

        val allSettings = accountRegionRepository.findAllRegionSettings()
        val parentRegions = availableRegions(accountRegionRepository.findByAccountUid(userSecurityContext.getAccountUid()))
        (enabledRegions.orEmpty() + listOfNotNull(defaultRegion)).forEach { region ->
            require(findRegion(region, allSettings).isPublic || region in parentRegions) { "Region $region is not available" }
        }
    }

    suspend fun createSubAccountRegion(subAccountUid: UUID, defaultRegion: String?, enabledRegions: List<String>?): AccountRegion? =
        try {
            val parentRegion = accountRegionRepository.findByAccountUid(userSecurityContext.getAccountUid())
            val publicRegions = accountRegionRepository.findAllRegionSettings().filter { it.isPublic }.map { it.region }.toSet()
            val accountRegion = if (enabledRegions != null) {
                val enabled = enabledRegions.toSet()
                AccountRegion(
                    accountUid = subAccountUid.toString(),
                    defaultRegion = defaultRegion ?: parentRegion?.defaultRegion?.takeIf { it in enabled } ?: enabledRegions.first(),
                    hiddenRegions = enabled - publicRegions,
                    enabledRegions = enabled,
                )
            } else {
                val subAccountDefaultRegion = defaultRegion ?: parentRegion?.defaultRegion ?: configDefaultRegion
                AccountRegion(
                    accountUid = subAccountUid.toString(),
                    defaultRegion = subAccountDefaultRegion,
                    hiddenRegions = availableRegions(parentRegion) - publicRegions,
                    enabledRegions = parentRegion?.enabledRegions?.plus(subAccountDefaultRegion),
                )
            }
            accountRegionRepository.save(accountRegion)
            accountRegion
        } catch (e: Exception) {
            logger.error(e) { "Failed to save region of sub-account $subAccountUid" }
            null
        }

    private fun findRegion(region: String, allSettings: List<RegionSettings>): RegionSettings =
        allSettings.find { it.region == region } ?: throw IllegalArgumentException("Region $region does not exist")

    private fun availableRegions(accountRegion: AccountRegion?): Set<String> =
        accountRegion?.let { it.hiddenRegions.orEmpty() + listOfNotNull(it.defaultRegion) }.orEmpty()

    private fun toResponse(accountRegion: AccountRegion?, allSettings: List<RegionSettings>): AccountRegionsResponseDto {
        val defaultRegion = accountRegion?.defaultRegion ?: configDefaultRegion
        val accountRegions = availableRegions(accountRegion) + defaultRegion
        val enabledRegions = accountRegion?.enabledRegions

        val regions = allSettings
            .filter { it.isPublic || it.region in accountRegions }
            .map {
                RegionDto(
                    region = it.region,
                    name = it.name ?: it.region,
                    isDefault = it.region == defaultRegion,
                    isEnabled = it.region == defaultRegion || it.region in enabledRegions.orEmpty(),
                )
            }
            .sortedBy { it.name }

        return AccountRegionsResponseDto(
            defaultRegion = defaultRegion,
            regions = regions,
            mirroredRegions = accountRegion?.mirroredRegions.orEmpty(),
        )
    }
}
