package cl.fintech.pagoflex.data.remote

import java.util.Base64

object CredencialesSesion {

    @Volatile
    private var autorizacion: String? = null

    @Synchronized
    fun establecer(correo: String, contrasena: String) {
        require(correo.isNotBlank() && contrasena.isNotEmpty())

        val datos = "${correo.trim()}:$contrasena"

        val codificado = Base64.getEncoder()
            .encodeToString(datos.toByteArray(Charsets.UTF_8))

        autorizacion = "Basic $codificado"
    }

    fun obtener(): String? = autorizacion

    @Synchronized
    fun actualizarCorreo(
        correoAnterior: String,
        correoNuevo: String,
        autorizacionAnterior: String?
    ) {
        val actual = autorizacion ?: return
        if (actual != autorizacionAnterior || correoNuevo.isBlank()) return

        val datos = String(
            Base64.getDecoder().decode(actual.removePrefix("Basic ")),
            Charsets.UTF_8
        )
        val separador = datos.indexOf(':')
        if (separador <= 0) return
        if (!datos.substring(0, separador).equals(correoAnterior.trim(), ignoreCase = true)) return

        establecer(correoNuevo, datos.substring(separador + 1))
    }

    @Synchronized
    fun limpiar() {
        autorizacion = null
    }
}