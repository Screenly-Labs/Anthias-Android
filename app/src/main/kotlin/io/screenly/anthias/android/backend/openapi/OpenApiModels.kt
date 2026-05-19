package io.screenly.anthias.android.backend.openapi

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class OpenApiSpec(
    val openapi: String = "3.0.3",
    val info: OpenApiInfo,
    val paths: Map<String, PathItem>,
    val components: Components? = null,
)

@Serializable
data class OpenApiInfo(val title: String, val version: String, val description: String? = null)

@Serializable
data class Components(val schemas: Map<String, JsonElement>? = null)

@Serializable
data class PathItem(
    val get: Operation? = null,
    val post: Operation? = null,
    val put: Operation? = null,
    val patch: Operation? = null,
    val delete: Operation? = null,
)

@Serializable
data class Operation(
    val summary: String,
    val description: String? = null,
    val operationId: String? = null,
    val tags: List<String>? = null,
    val parameters: List<Parameter>? = null,
    val requestBody: RequestBody? = null,
    val responses: Map<String, ApiResponse>,
)

@Serializable
data class Parameter(
    val name: String,
    @SerialName("in") val location: String,
    val description: String? = null,
    val required: Boolean? = null,
    val schema: JsonElement,
)

@Serializable
data class RequestBody(
    val description: String? = null,
    val required: Boolean? = null,
    val content: Map<String, MediaType>,
)

@Serializable
data class MediaType(val schema: JsonElement)

@Serializable
data class ApiResponse(
    val description: String,
    val content: Map<String, MediaType>? = null,
)

// NOT serializable — internal only
data class EndpointSpec(val path: String, val method: String, val operation: Operation)

fun ref(name: String): JsonElement = buildJsonObject { put("\$ref", "#/components/schemas/$name") }
fun arrayOf(schema: JsonElement): JsonElement = buildJsonObject { put("type", "array"); put("items", schema) }
fun stringSchema(): JsonElement = buildJsonObject { put("type", "string") }
fun intSchema(): JsonElement = buildJsonObject { put("type", "integer") }
fun boolSchema(): JsonElement = buildJsonObject { put("type", "boolean") }
fun numberSchema(): JsonElement = buildJsonObject { put("type", "number") }
fun jsonBody(schemaName: String, description: String? = null) = RequestBody(
    description = description,
    required = true,
    content = mapOf("application/json" to MediaType(ref(schemaName)))
)
fun pathParam(name: String, description: String? = null) = Parameter(
    name = name,
    location = "path",
    description = description,
    required = true,
    schema = stringSchema()
)
fun okJson(schemaName: String, description: String = "Success") = ApiResponse(
    description,
    content = mapOf("application/json" to MediaType(ref(schemaName)))
)
fun okJsonArray(schemaName: String, description: String = "Success") = ApiResponse(
    description,
    content = mapOf("application/json" to MediaType(arrayOf(ref(schemaName))))
)
fun noContent() = ApiResponse("No content")
fun badRequest() = ApiResponse(
    "Bad request",
    content = mapOf("application/json" to MediaType(ref("Error")))
)
fun notFound() = ApiResponse(
    "Not found",
    content = mapOf("application/json" to MediaType(ref("Error")))
)
