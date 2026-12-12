package com.stepwise.app.data.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

enum class HcStatus { NOT_SUPPORTED, NEEDS_UPDATE, AVAILABLE }

data class HcDay(val epochDay: Long, val steps: Int, val distanceM: Double, val activeKcal: Double?)

data class HcWeight(val recordId: String, val time: Instant, val kg: Double, val source: String)

/**
 * Thin wrapper over Health Connect. Totals always come from the aggregate APIs, which
 * Health Connect deduplicates across phone, watch and other apps using the user's
 * data-source priority. Raw StepsRecords are never summed.
 */
@Singleton
class HealthConnectManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val stepsPermission = HealthPermission.getReadPermission(StepsRecord::class)
    val distancePermission = HealthPermission.getReadPermission(DistanceRecord::class)
    val caloriesPermission = HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
    val weightPermission = HealthPermission.getReadPermission(WeightRecord::class)

    val permissions: Set<String> = setOf(stepsPermission, distancePermission, caloriesPermission, weightPermission)

    fun status(): HcStatus = when (HealthConnectClient.getSdkStatus(context, PROVIDER_PACKAGE)) {
        HealthConnectClient.SDK_AVAILABLE -> HcStatus.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HcStatus.NEEDS_UPDATE
        else -> HcStatus.NOT_SUPPORTED
    }

    private fun client(): HealthConnectClient? =
        if (status() == HcStatus.AVAILABLE) HealthConnectClient.getOrCreate(context) else null

    suspend fun grantedPermissions(): Set<String> = try {
        client()?.permissionController?.getGrantedPermissions() ?: emptySet()
    } catch (e: Exception) {
        emptySet()
    }

    suspend fun hasStepsPermission(): Boolean = stepsPermission in grantedPermissions()

    /** Daily totals in the user's local days, inclusive of [to]. */
    suspend fun readDays(from: LocalDate, to: LocalDate, granted: Set<String>): List<HcDay> {
        val client = client() ?: return emptyList()
        val metrics = mutableSetOf<AggregateMetric<*>>(StepsRecord.COUNT_TOTAL)
        if (distancePermission in granted) metrics += DistanceRecord.DISTANCE_TOTAL
        if (caloriesPermission in granted) metrics += ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL

        val buckets = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = metrics,
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                timeRangeSlicer = Period.ofDays(1),
            )
        )
        return buckets.map { bucket ->
            val result = bucket.result
            HcDay(
                epochDay = bucket.startTime.toLocalDate().toEpochDay(),
                steps = (result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt(),
                distanceM = result[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0,
                activeKcal = result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
            )
        }
    }

    /** Steps per local hour (0..23) for one day. */
    suspend fun readHours(day: LocalDate, zone: ZoneId): List<Pair<Int, Int>> {
        val client = client() ?: return emptyList()
        val buckets = client.aggregateGroupByDuration(
            AggregateGroupByDurationRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(
                    day.atStartOfDay(zone).toInstant(),
                    day.plusDays(1).atStartOfDay(zone).toInstant(),
                ),
                timeRangeSlicer = Duration.ofHours(1),
            )
        )
        return buckets.map { bucket ->
            val hour = bucket.startTime.atZone(zone).hour
            hour to (bucket.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
        }
    }

    suspend fun readWeights(since: Instant): List<HcWeight> {
        val client = client() ?: return emptyList()
        val response = client.readRecords(
            ReadRecordsRequest(
                recordType = WeightRecord::class,
                timeRangeFilter = TimeRangeFilter.after(since),
            )
        )
        return response.records.map { record ->
            HcWeight(
                recordId = record.metadata.id,
                time = record.time,
                kg = record.weight.inKilograms,
                source = record.metadata.dataOrigin.packageName,
            )
        }
    }

    /** Opens Health Connect's own settings, where users manage permissions and source priority. */
    fun settingsIntent(): Intent {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            "android.health.connect.action.HEALTH_HOME_SETTINGS"
        } else {
            "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
        }
        return Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun installIntent(): Intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("market://details?id=$PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"),
    ).setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
    }
}
