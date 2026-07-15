package cat.quadern.shared.api

import cat.quadern.shared.model.ActivityCreate
import cat.quadern.shared.model.ActivityOut
import cat.quadern.shared.model.CampOut
import cat.quadern.shared.model.MeOut
import cat.quadern.shared.model.SyncChanges
import cat.quadern.shared.model.TokenResponse
import cat.quadern.shared.model.VehicleCreate
import cat.quadern.shared.model.VehicleOut
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

class ApiException(val status: Int, message: String) : Exception(message)

/**
 * Client de l'API del Quadern (login Keycloak per password grant — només dev/v0.3;
 * PKCE arribarà amb el flux complet de la app). Manté tokens en memòria i refresca
 * automàticament en caducar.
 */
class QuadernClient(
    private val apiUrl: String,
    private val keycloakUrl: String,
    private val realm: String = "quadern-agricola",
    private val clientId: String = "app-mobil",
) {
    private val http = HttpClient {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
        expectSuccess = false
    }

    var tokens: TokenResponse? = null
        private set
    var tenantId: String? = null

    private val tokenUrl
        get() = "$keycloakUrl/realms/$realm/protocol/openid-connect/token"

    suspend fun login(username: String, password: String) {
        val resp = http.submitForm(
            url = tokenUrl,
            formParameters = parameters {
                append("grant_type", "password")
                append("client_id", clientId)
                append("username", username)
                append("password", password)
            },
        )
        if (!resp.status.isSuccess()) {
            throw ApiException(resp.status.value, "Login incorrecte (${resp.status.value})")
        }
        tokens = resp.body()
    }

    private suspend fun refresh(): Boolean {
        val rt = tokens?.refreshToken ?: return false
        val resp = http.submitForm(
            url = tokenUrl,
            formParameters = parameters {
                append("grant_type", "refresh_token")
                append("client_id", clientId)
                append("refresh_token", rt)
            },
        )
        if (!resp.status.isSuccess()) return false
        tokens = resp.body()
        return true
    }

    private fun HttpRequestBuilder.authHeaders() {
        tokens?.let { header("Authorization", "Bearer ${it.accessToken}") }
        tenantId?.let { header("X-Tenant-Id", it) }
    }

    private suspend fun request(block: suspend () -> HttpResponse): HttpResponse {
        var resp = block()
        if (resp.status == HttpStatusCode.Unauthorized && refresh()) {
            resp = block()
        }
        if (!resp.status.isSuccess()) {
            throw ApiException(resp.status.value, resp.bodyAsText())
        }
        return resp
    }

    suspend fun me(): MeOut =
        request { http.get("$apiUrl/me") { authHeaders() } }.body()

    suspend fun vehicles(): List<VehicleOut> =
        request { http.get("$apiUrl/vehicles") { authHeaders() } }.body()

    suspend fun camps(): List<CampOut> =
        request { http.get("$apiUrl/camps") { authHeaders() } }.body()

    /** Troba el camp que conté la posició GPS (404 → ApiException). */
    suspend fun locateCamp(lat: Double, lng: Double): CampOut =
        request { http.get("$apiUrl/camps/locate?lat=$lat&lng=$lng") { authHeaders() } }.body()

    suspend fun addVehicle(vehicle: VehicleCreate): VehicleOut =
        request {
            http.post("$apiUrl/vehicles") {
                authHeaders()
                contentType(ContentType.Application.Json)
                setBody(vehicle)
            }
        }.body()

    /** Canvis des del cursor (o estat complet si since == null). */
    suspend fun syncChanges(since: String?): SyncChanges =
        request {
            val url = if (since != null) "$apiUrl/sync/changes?since=$since"
                      else "$apiUrl/sync/changes"
            http.get(url) { authHeaders() }
        }.body()

    suspend fun activities(): List<ActivityOut> =
        request { http.get("$apiUrl/activitats") { authHeaders() } }.body()

    /** Crea una activitat; el servidor deduplica per client_id (idempotent). */
    suspend fun addActivity(activity: ActivityCreate): ActivityOut =
        request {
            http.post("$apiUrl/activitats") {
                authHeaders()
                contentType(ContentType.Application.Json)
                setBody(activity)
            }
        }.body()
}
