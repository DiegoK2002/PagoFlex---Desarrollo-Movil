package cl.fintech.pagoflex.util

import com.google.gson.JsonParser
import retrofit2.HttpException

object ErroresApi {


    fun mensajeServidor(error: HttpException): String {
        return try {
            val cuerpo = error.response()?.errorBody()?.string().orEmpty()
            val json = JsonParser.parseString(cuerpo).asJsonObject
            val campos = json.get("campos")

            if (campos != null && campos.isJsonObject &&
                campos.asJsonObject.size() > 0) {
                campos.asJsonObject.entrySet()
                    .joinToString(". ") { it.value.asString }
            } else {
                json.get("mensaje")?.asString.orEmpty()
            }
        } catch (excepcion: Exception) {
            ""
        }
    }

}
