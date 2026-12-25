import com.example.petstore.Client
import com.example.petstore.DefaultApiClient
import com.example.petstore.api.options.GetBySwatchOptions
import com.example.petstore.errors.ApiException
import com.example.petstore.models.Allowance
import com.example.petstore.models.Counters
import com.example.petstore.models.DryFood
import com.example.petstore.models.Freeform
import com.example.petstore.models.GeoPoint
import com.example.petstore.models.Medication
import com.example.petstore.models.Nested
import com.example.petstore.models.Pet
import com.example.petstore.models.PetFood
import com.example.petstore.models.PetTreatment
import com.example.petstore.models.Sparse
import com.example.petstore.models.Surgery
import com.example.petstore.models.Swatch
import com.github.luben.zstd.Zstd
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.Base64
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** The JSON of a pet with the id 8, compressed with Brotli. */
private const val PET_AS_BROTLI =
    "CxyAeyJpZCI6OCwibmFtZSI6IkJyaWUiLCJwaG90b1VybHMiOlsiaHR0cDovL2EuZXhhbXBsZS8xIl19Aw=="

/** A pet with the id 9, compressed with Zstandard, whose decoder is found by name and calls native code. */
private val PET_AS_ZSTD = """{"id":9,"name":"Zed","photoUrls":["http://a.example/1"]}"""

/** The target of the last request, as it was sent. */
@Volatile
private var asked = ""

/** The server answers with the body it was sent: under /echo with status 200, under /refuse with status 422. */
private fun serve(): HttpServer =
    HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            asked = exchange.requestURI.toString()
            val sent = exchange.requestBody.readBytes()
            val encoding = mapOf("/8" to "br", "/9" to "zstd")[exchange.requestURI.path.removePrefix("/pet")]
            val body =
                when {
                    encoding == "zstd" -> Zstd.compress(PET_AS_ZSTD.toByteArray())
                    encoding == "br" -> Base64.getDecoder().decode(PET_AS_BROTLI)
                    sent.isEmpty() -> """{"id":7,"name":"Rex","photoUrls":["http://a.example/1"],"status":"sold"}""".toByteArray()
                    else -> sent
                }
            encoding?.let { exchange.responseHeaders.add("Content-Encoding", it) }
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(if (exchange.requestURI.path == "/refuse") 422 else 200, body.size.toLong())
            exchange.responseBody.write(body)
            exchange.close()
        }
        start()
    }

/** Writes a value to the wire and reads it back, and prints both. */
private suspend inline fun <reified T : Any> trip(
    client: Client,
    value: T,
) {
    println(client.request("POST", "/echo", body = value).rawBody)
    try {
        client.request("POST", "/refuse", body = value)
    } catch (e: ApiException) {
        println("  ${e.statusCode} read back equal: ${e.getTypedErrorBody<T>() == value}")
    }
}

fun main() {
    val server = serve()
    try {
        run(server.address.port)
    } finally {
        server.stop(0)
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun run(port: Int) {
    val part = mapOf("id" to Uuid.parse("123e4567-e89b-12d3-a456-426614174000"))
    val multipart = mapOf("Content-Type" to "multipart/form-data")
    val sent = runBlocking { DefaultApiClient().use { it.sendRequest("POST", "http://127.0.0.1:$port/echo", multipart, part) } }
    println(sent.body.lines().filterNot { it.startsWith("--") })
    Client.withToken("http://127.0.0.1:$port", "secret").use { client ->
        runBlocking {
            val rex =
                Pet(
                    name = "Rex",
                    photoUrls = setOf("http://a.example/1"),
                    status = Pet.StatusEnum.SOLD,
                    homepageUrl = URI("http://a.example"),
                    weightKg = BigDecimal("12.50"),
                )
            println(client.pet.getPetById(7))
            println(client.pet.getPetById(8))
            println(client.pet.getPetById(9))
            client.store.getBySwatch(Swatch.RED, GetBySwatchOptions(querySwatch = Swatch.GREEN))
            println(asked)
            println(client.pet.addPet(rex))
            trip(client, rex)
            trip(client, Counters("typed", mutableMapOf("one" to 1)))
            trip(client, Sparse("nullable", mutableMapOf("none" to null, "some" to "x")))
            trip(client, Freeform("free", mutableMapOf("deep" to mapOf("list" to listOf(1L, "b")))))
            trip(client, Allowance(grade = Allowance.GradeEnum.entries.first(), fee = BigDecimal("0.10")))
            trip(client, PetFood(DryFood(weightKg = 2.5)))
            trip(client, PetTreatment(listOf(Medication("aspirin", notes = "calm"), Surgery("cast", 5, "calm"))))
            trip(client, Nested(Counters("in a property", mutableMapOf("n" to 3))))
            trip(client, GeoPoint(1.5, 2.5, "x"))
            println(client.request("POST", "/echo", body = mapOf("extras" to listOf(Counters("in a list", mutableMapOf("n" to 2))))).rawBody)
        }
    }
}
