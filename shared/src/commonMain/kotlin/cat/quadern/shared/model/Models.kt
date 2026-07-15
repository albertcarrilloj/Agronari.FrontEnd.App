package cat.quadern.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 0,
)

@Serializable
data class MembershipOut(
    @SerialName("tenant_id") val tenantId: String,
    @SerialName("tenant_name") val tenantName: String,
    val role: String,
)

@Serializable
data class MeOut(
    val id: String,
    val username: String,
    val email: String,
    @SerialName("full_name") val fullName: String = "",
    val phone: String = "",
    val roles: List<String> = emptyList(),
    val memberships: List<MembershipOut> = emptyList(),
)

@Serializable
data class VehicleOut(
    val id: String,
    @SerialName("tenant_id") val tenantId: String,
    val name: String,
    @SerialName("vehicle_type") val vehicleType: String,
    val brand: String = "",
    val model: String = "",
    @SerialName("roma_number") val romaNumber: String = "",
    val notes: String = "",
    val active: Boolean = true,
)

@Serializable
data class VehicleCreate(
    val name: String,
    @SerialName("vehicle_type") val vehicleType: String = "altres",
    val brand: String = "",
    val model: String = "",
    @SerialName("roma_number") val romaNumber: String = "",
    val notes: String = "",
)

val VEHICLE_TYPES = listOf("tractor", "atomitzador", "polvoritzador", "motxilla", "altres")

@Serializable
data class SyncChanges(
    @SerialName("server_time") val serverTime: String,
    val full: Boolean = false,
    val camps: List<CampOut> = emptyList(),
    val vehicles: List<VehicleOut> = emptyList(),
    val activitats: List<ActivityOut> = emptyList(),
)

@Serializable
data class TreatmentIn(
    @SerialName("product_registration") val productRegistration: String,
    @SerialName("product_name") val productName: String = "",
    val crop: String = "",
    val pest: String = "",
    val dose: Double,
    @SerialName("dose_unit") val doseUnit: String = "l/ha",
    val quantity: Double,
    @SerialName("quantity_unit") val quantityUnit: String = "l",
    @SerialName("area_treated_ha") val areaTreatedHa: Double? = null,
    @SerialName("advisor_name") val advisorName: String = "",
    @SerialName("advisor_ropo") val advisorRopo: String = "",
    val efficacy: String = "",
)

@Serializable
data class ActivityCreate(
    @SerialName("camp_id") val campId: String,
    @SerialName("activity_type") val activityType: String = "fitosanitari",
    @SerialName("activity_date") val activityDate: String, // ISO yyyy-MM-dd
    @SerialName("applicator_name") val applicatorName: String = "",
    @SerialName("applicator_ropo") val applicatorRopo: String = "",
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val notes: String = "",
    val treatment: TreatmentIn? = null,
    @SerialName("client_id") val clientId: String? = null,
)

@Serializable
data class ActivityOut(
    val id: String,
    @SerialName("camp_id") val campId: String,
    @SerialName("activity_type") val activityType: String,
    @SerialName("activity_date") val activityDate: String,
    @SerialName("applicator_name") val applicatorName: String = "",
    val treatment: TreatmentIn? = null,
    @SerialName("client_id") val clientId: String? = null,
)

@Serializable
data class CampOut(
    val id: String,
    @SerialName("tenant_id") val tenantId: String,
    val name: String,
    @SerialName("sigpac_code") val sigpacCode: String = "",
    val crop: String = "",
    @SerialName("area_ha") val areaHa: Double? = null,
    val irrigated: Boolean = false,
    @SerialName("centroid_lat") val centroidLat: Double? = null,
    @SerialName("centroid_lng") val centroidLng: Double? = null,
    val active: Boolean = true,
)
